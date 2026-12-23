#!/usr/bin/env python3
"""Small Docker CLI simulator for offline delivery script tests."""

import base64
import hashlib
import io
import json
import os
import pathlib
import sys
import tarfile


def die(message):
    print(f"fake-docker: {message}", file=sys.stderr)
    raise SystemExit(1)


def state_root():
    value = os.environ.get("FAKE_DOCKER_STATE")
    if not value:
        die("FAKE_DOCKER_STATE is required")
    root = pathlib.Path(value)
    root.mkdir(parents=True, exist_ok=True)
    return root


def load_state(root):
    path = root / "state.json"
    if path.exists():
        return json.loads(path.read_text(encoding="utf-8"))
    return {"images": {}, "build_order": []}


def save_state(root, state):
    (root / "state.json").write_text(
        json.dumps(state, indent=2, sort_keys=True), encoding="utf-8"
    )


def image_config(ref, platform):
    os_name, architecture = platform.split("/", 1)
    document = {
        "architecture": architecture,
        "os": os_name,
        "config": {"Labels": {"org.example.fake-ref": ref}},
        "rootfs": {"type": "layers", "diff_ids": []},
    }
    return json.dumps(document, sort_keys=True, separators=(",", ":")).encode("utf-8")


def parse_build(args):
    platform = None
    tag = None
    index = 0
    while index < len(args):
        value = args[index]
        if value == "--platform":
            index += 1
            if index >= len(args):
                die("--platform needs a value")
            platform = args[index]
        elif value == "--tag":
            index += 1
            if index >= len(args):
                die("--tag needs a value")
            tag = args[index]
        elif not value.startswith("-"):
            context = value
            index += 1
            if index != len(args):
                die("unexpected trailing arguments to build")
            if not platform or not tag:
                die("build requires --platform and --tag")
            return platform, tag, context
        index += 1
    die("build context is missing")


def command_version():
    print("fake-docker 0.0")


def command_image_inspect(args, root):
    fmt = None
    refs = []
    index = 0
    while index < len(args):
        if args[index] in ("--format", "-f"):
            index += 1
            if index >= len(args):
                die("--format needs a value")
            fmt = args[index]
        else:
            refs.append(args[index])
        index += 1
    if len(refs) != 1:
        die("image inspect expects one reference")
    state = load_state(root)
    image = state["images"].get(refs[0])
    if image is None:
        die(f"No such image: {refs[0]}")
    if fmt == "{{.Id}}":
        print(image["id"])
    elif fmt == "{{.Os}}/{{.Architecture}}":
        print(image["platform"])
    elif fmt is None:
        print(json.dumps([{"Id": image["id"], "Os": image["platform"].split("/")[0],
                           "Architecture": image["platform"].split("/")[1]}]))
    else:
        die(f"unsupported image inspect format: {fmt}")


def command_build(args, root):
    platform, tag, context = parse_build(args)
    state = load_state(root)
    if tag in state["images"]:
        die(f"tag already exists: {tag}")
    context_path = pathlib.Path(context)
    if not (context_path / "Dockerfile").is_file():
        die(f"Dockerfile is missing in build context: {context}")
    config = image_config(tag, platform)
    config_digest = "sha256:" + hashlib.sha256(config).hexdigest()
    # Docker 29 with containerd image store can report a manifest/index digest
    # as .Id. Keep it distinct from the config blob digest to catch scripts
    # that mistake one digest for the other.
    runtime_id = "sha256:" + hashlib.sha256(b"fake-index:" + config).hexdigest()
    state["images"][tag] = {
        "id": runtime_id,
        "config_digest": config_digest,
        "platform": platform,
        "config_b64": base64.b64encode(config).decode("ascii"),
    }
    if "/backend:" in tag:
        state["build_order"].append("backend")
    elif "/frontend:" in tag:
        state["build_order"].append("frontend")
    else:
        state["build_order"].append(tag)
    save_state(root, state)
    print(f"Successfully built {runtime_id} tagged {tag}")


def command_save(args, root):
    output = None
    refs = []
    index = 0
    while index < len(args):
        value = args[index]
        if value in ("--output", "-o"):
            index += 1
            if index >= len(args):
                die("--output needs a value")
            output = args[index]
        else:
            refs.append(value)
        index += 1
    if not output or not refs:
        die("save requires --output and at least one reference")
    state = load_state(root)
    manifest_entries = []
    configs = {}
    blobs = {}
    oci_descriptors = []
    for ref in refs:
        image = state["images"].get(ref)
        if image is None:
            die(f"No such image: {ref}")
        config_bytes = base64.b64decode(image["config_b64"])
        config_hex = hashlib.sha256(config_bytes).hexdigest()
        config_digest = "sha256:" + config_hex
        config_path = f"configs/{config_hex}.json"
        configs[config_path] = config_bytes
        manifest_entries.append({
            "Config": config_path,
            "RepoTags": [ref],
            "Layers": [],
        })
        image_manifest = {
            "schemaVersion": 2,
            "mediaType": "application/vnd.oci.image.manifest.v1+json",
            "config": {
                "mediaType": "application/vnd.oci.image.config.v1+json",
                "digest": config_digest,
                "size": len(config_bytes),
            },
            "layers": [],
        }
        manifest_bytes = json.dumps(
            image_manifest, sort_keys=True, separators=(",", ":")
        ).encode("utf-8")
        manifest_digest = "sha256:" + hashlib.sha256(manifest_bytes).hexdigest()
        blobs[config_hex] = config_bytes
        blobs[manifest_digest.split(":", 1)[1]] = manifest_bytes
        os_name, architecture = platform_for_image_config(config_bytes)
        oci_descriptors.append({
            "mediaType": "application/vnd.oci.image.manifest.v1+json",
            "digest": manifest_digest,
            "size": len(manifest_bytes),
            "platform": {"os": os_name, "architecture": architecture},
            "annotations": {
                "io.containerd.image.name": ref,
                "org.opencontainers.image.ref.name": ref,
            },
        })
    manifest_bytes = json.dumps(manifest_entries, separators=(",", ":")).encode("utf-8")
    with tarfile.open(output, "w") as archive:
        if os.environ.get("FAKE_DOCKER_SAVE_FORMAT") == "oci":
            files = {
                "oci-layout": json.dumps({"imageLayoutVersion": "1.0.0"}).encode("utf-8"),
                "index.json": json.dumps({
                    "schemaVersion": 2,
                    "mediaType": "application/vnd.oci.image.index.v1+json",
                    "manifests": oci_descriptors,
                }, sort_keys=True, separators=(",", ":")).encode("utf-8"),
            }
            for digest_hex, data in blobs.items():
                files[f"blobs/sha256/{digest_hex}"] = data
            for name, data in files.items():
                add_tar_file(archive, name, data)
        else:
            add_tar_file(archive, "manifest.json", manifest_bytes)
            for name, data in configs.items():
                add_tar_file(archive, name, data)
    print(f"Saved {len(refs)} images to {output}")


def platform_for_image_config(config_bytes):
    config = json.loads(config_bytes)
    return config["os"], config["architecture"]


def add_tar_file(archive, name, data):
    info = tarfile.TarInfo(name)
    info.size = len(data)
    info.mode = 0o644
    archive.addfile(info, io.BytesIO(data))


def main():
    if len(sys.argv) < 2:
        die("missing command")
    command = sys.argv[1]
    root = state_root()
    if command == "version":
        command_version()
    elif command == "image" and len(sys.argv) >= 3 and sys.argv[2] == "inspect":
        command_image_inspect(sys.argv[3:], root)
    elif command == "build":
        command_build(sys.argv[2:], root)
    elif command == "save":
        command_save(sys.argv[2:], root)
    else:
        die(f"unsupported fake docker command: {' '.join(sys.argv[1:])}")


if __name__ == "__main__":
    main()
