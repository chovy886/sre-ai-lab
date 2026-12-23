#!/usr/bin/env python3
"""Small containerd ctr simulator for offline delivery script tests."""

import base64
import hashlib
import io
import json
import os
import pathlib
import sys
import tarfile


def die(message):
    print(f"fake-ctr: {message}", file=sys.stderr)
    raise SystemExit(1)


def state_root():
    value = os.environ.get("FAKE_CTR_STATE")
    if not value:
        die("FAKE_CTR_STATE is required")
    root = pathlib.Path(value)
    (root / "blobs").mkdir(parents=True, exist_ok=True)
    return root


def load_state(root):
    path = root / "state.json"
    if path.exists():
        return json.loads(path.read_text(encoding="utf-8"))
    return {"images": {}}


def save_state(root, state):
    (root / "state.json").write_text(
        json.dumps(state, indent=2, sort_keys=True), encoding="utf-8"
    )


def store_blob(root, data):
    digest = "sha256:" + hashlib.sha256(data).hexdigest()
    (root / "blobs" / digest.split(":", 1)[1]).write_bytes(data)
    return digest


def log_call(args):
    path = os.environ.get("FAKE_CTR_CALL_LOG")
    if path:
        log_path = pathlib.Path(path)
        log_path.parent.mkdir(parents=True, exist_ok=True)
        with open(log_path, "a", encoding="utf-8") as handle:
            handle.write(" ".join(args) + "\n")


def read_member(archive, name):
    for candidate in (name, "./" + name):
        try:
            member = archive.getmember(candidate)
            break
        except KeyError:
            continue
    else:
        die(f"archive member missing: {name}")
    extracted = archive.extractfile(member)
    if extracted is None:
        die(f"cannot read archive member: {name}")
    return extracted.read()


def read_optional_member(archive, name):
    for candidate in (name, "./" + name):
        try:
            member = archive.getmember(candidate)
            break
        except KeyError:
            continue
    else:
        return None
    extracted = archive.extractfile(member)
    if extracted is None:
        die(f"cannot read archive member: {name}")
    return extracted.read()


def import_archive(path, root):
    state = load_state(root)
    with tarfile.open(path, "r:*") as archive:
        oci_index_bytes = read_optional_member(archive, "index.json")
        if oci_index_bytes is None:
            manifest_bytes = read_member(archive, "manifest.json")
            entries = json.loads(manifest_bytes)
            for entry in entries:
                config_bytes = read_member(archive, entry["Config"])
                config_digest = store_blob(root, config_bytes)
                config = json.loads(config_bytes)
                platform = f"{config['os']}/{config['architecture']}"
                manifest = {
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
                    manifest, sort_keys=True, separators=(",", ":")
                ).encode("utf-8")
                target_digest = store_blob(root, manifest_bytes)
                for ref in entry["RepoTags"]:
                    if ref in state["images"]:
                        die(f"image already exists: {ref}")
                    state["images"][ref] = {
                        "target": target_digest,
                        "config": config_digest,
                        "platform": platform,
                    }
        else:
            index = json.loads(oci_index_bytes)
            for descriptor in index["manifests"]:
                annotations = descriptor.get("annotations", {})
                ref = annotations.get("io.containerd.image.name")
                if ref is None:
                    ref = annotations.get("org.opencontainers.image.ref.name")
                if ref is None:
                    die("OCI descriptor is missing a full image name annotation")
                manifest_digest = descriptor["digest"]
                manifest_bytes = read_member(
                    archive, "blobs/sha256/" + manifest_digest.split(":", 1)[1]
                )
                manifest = json.loads(manifest_bytes)
                config_digest = manifest["config"]["digest"]
                config_bytes = read_member(
                    archive, "blobs/sha256/" + config_digest.split(":", 1)[1]
                )
                config = json.loads(config_bytes)
                platform = f"{config['os']}/{config['architecture']}"
                store_blob(root, config_bytes)
                store_blob(root, manifest_bytes)
                if ref in state["images"]:
                    die(f"image already exists: {ref}")
                state["images"][ref] = {
                    "target": manifest_digest,
                    "config": config_digest,
                    "platform": platform,
                }
    save_state(root, state)
    print(f"imported {path}")


def command_images(args, root):
    if not args:
        die("images command is missing")
    state = load_state(root)
    if args[0] == "ls":
        quiet = "-q" in args or "--quiet" in args
        if quiet:
            for ref in sorted(state["images"]):
                print(ref)
            return
        print("REF TYPE DIGEST SIZE PLATFORMS LABELS")
        for ref in sorted(state["images"]):
            image = state["images"][ref]
            print(
                ref,
                "application/vnd.oci.image.manifest.v1+json",
                image["target"],
                "1",
                image["platform"],
                "-",
            )
        return
    if args[0] == "import":
        if len(args) != 2:
            die("images import expects an archive path")
        if os.environ.get("FAKE_CTR_FAIL_IMPORT") == "1":
            die("simulated import failure")
        import_archive(args[1], root)
        return
    die(f"unsupported images command: {' '.join(args)}")


def command_content(args, root):
    if len(args) != 2 or args[0] != "get":
        die("content get expects one digest")
    digest = args[1]
    if not digest.startswith("sha256:"):
        die(f"unsupported digest: {digest}")
    path = root / "blobs" / digest.split(":", 1)[1]
    if not path.is_file():
        die(f"content not found: {digest}")
    sys.stdout.buffer.write(path.read_bytes())


def main():
    args = sys.argv[1:]
    if not args:
        die("missing command")
    namespace = None
    if len(args) >= 2 and args[0] in ("-n", "--namespace"):
        namespace = args[1]
        args = args[2:]
    if namespace is None:
        die("namespace is required")
    if args == ["version"]:
        log_call(args)
        print("fake-ctr 0.0")
        return
    log_call(args)
    root = state_root()
    if args[0] == "images":
        command_images(args[1:], root)
    elif args[0] == "content":
        command_content(args[1:], root)
    else:
        die(f"unsupported fake ctr command: {' '.join(args)}")


if __name__ == "__main__":
    main()
