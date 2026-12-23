#!/usr/bin/env bash
# Verify and import the two shop images into S2's Kubernetes containerd
# namespace. This script never deletes images, changes tags, or touches
# Kubernetes resources.
set -Eeuo pipefail

NAMESPACE="k8s.io"
MIN_HEADROOM_BYTES=536870912

fail() {
    printf 'ERROR: %s\n' "$*" >&2
    exit 1
}

usage() {
    cat <<'EOF'
Usage:
  import-shop.sh --archive <path> --manifest <path> \
    --checksum <archive-sha256-from-S4> [--containerd-root /var/lib/containerd]

The checksum must come from the trusted S4 terminal, independently of the
manifest. The script verifies everything before importing with
"ctr -n k8s.io images import". It never removes old images or calls Kubernetes.
EOF
}

archive_path=""
manifest_path=""
expected_checksum=""
containerd_root="/var/lib/containerd"

while (($# > 0)); do
    case "$1" in
        --archive)
            (($# >= 2)) || fail "--archive requires a value"
            archive_path="$2"
            shift 2
            ;;
        --manifest)
            (($# >= 2)) || fail "--manifest requires a value"
            manifest_path="$2"
            shift 2
            ;;
        --checksum)
            (($# >= 2)) || fail "--checksum requires a value"
            expected_checksum="$2"
            shift 2
            ;;
        --containerd-root)
            (($# >= 2)) || fail "--containerd-root requires a value"
            containerd_root="$2"
            shift 2
            ;;
        -h|--help)
            usage
            exit 0
            ;;
        *)
            usage >&2
            fail "unknown argument: $1"
            ;;
    esac
done

[[ -n "$archive_path" ]] || fail "--archive is required"
[[ -n "$manifest_path" ]] || fail "--manifest is required"
[[ -n "$expected_checksum" ]] || fail "--checksum is required"

[[ -f "$archive_path" && -r "$archive_path" && -s "$archive_path" ]] ||
    fail "archive is missing, unreadable, or empty: $archive_path"
[[ -f "$manifest_path" && -r "$manifest_path" && -s "$manifest_path" ]] ||
    fail "manifest is missing, unreadable, or empty: $manifest_path"
[[ -d "$containerd_root" ]] ||
    fail "containerd root directory does not exist: $containerd_root"

for tool in ctr sha256sum awk df stat; do
    command -v "$tool" >/dev/null 2>&1 || fail "required command is missing: $tool"
done

python_bin=""
if command -v python3 >/dev/null 2>&1; then
    python_bin="python3"
elif command -v python >/dev/null 2>&1 &&
    python -c 'import sys; raise SystemExit(0 if sys.version_info[0] == 3 else 1)' >/dev/null 2>&1; then
    python_bin="python"
else
    fail "Python 3 is required to inspect archive metadata"
fi

if ! existing_images="$(ctr -n "$NAMESPACE" images ls -q 2>/dev/null)"; then
    fail "ctr cannot access containerd namespace $NAMESPACE (run with the required containerd permissions)"
fi

declare -A manifest_values=()
declare -A manifest_seen=()
all_required_keys=(
    format short_commit commit sequence tag platform archive_name
    archive_sha256 backend_ref backend_image_id frontend_ref frontend_image_id
    built_at_utc
)

while IFS= read -r line || [[ -n "$line" ]]; do
    line="${line%$'\r'}"
    [[ -z "$line" || "$line" == \#* ]] && continue
    [[ "$line" == *=* ]] || fail "manifest line is not key=value: $line"
    key="${line%%=*}"
    value="${line#*=}"
    [[ "$key" =~ ^[a-z][a-z0-9_]*$ ]] || fail "invalid manifest key: $key"
    [[ -z "${manifest_seen[$key]+x}" ]] || fail "duplicate manifest key: $key"
    case "$key" in
        format|short_commit|commit|sequence|tag|platform|archive_name|archive_sha256|backend_ref|backend_image_id|frontend_ref|frontend_image_id|built_at_utc)
            [[ -n "$value" ]] || fail "empty manifest value for key: $key"
            manifest_values["$key"]="$value"
            manifest_seen["$key"]=1
            ;;
        *)
            fail "unexpected manifest key: $key"
            ;;
    esac
done <"$manifest_path"

for key in "${all_required_keys[@]}"; do
    [[ -n "${manifest_values[$key]+x}" ]] || fail "manifest is missing required key: $key"
done

MF_FORMAT="${manifest_values[format]}"
MF_SHORT_COMMIT="${manifest_values[short_commit]}"
MF_COMMIT="${manifest_values[commit]}"
MF_SEQUENCE="${manifest_values[sequence]}"
MF_TAG="${manifest_values[tag]}"
MF_PLATFORM="${manifest_values[platform]}"
MF_ARCHIVE_NAME="${manifest_values[archive_name]}"
MF_ARCHIVE_SHA256="${manifest_values[archive_sha256]}"
MF_BACKEND_REF="${manifest_values[backend_ref]}"
MF_BACKEND_IMAGE_ID="${manifest_values[backend_image_id]}"
MF_FRONTEND_REF="${manifest_values[frontend_ref]}"
MF_FRONTEND_IMAGE_ID="${manifest_values[frontend_image_id]}"
MF_BUILT_AT_UTC="${manifest_values[built_at_utc]}"

[[ "$MF_FORMAT" == "shop-offline-release-v1" ]] ||
    fail "unsupported manifest format: $MF_FORMAT"
[[ "$MF_COMMIT" =~ ^[0-9a-f]{40}$ ]] ||
    fail "manifest commit is not a full 40-character SHA-1"
[[ "$MF_SHORT_COMMIT" =~ ^[0-9a-f]{12}$ ]] ||
    fail "manifest short_commit is not 12 hexadecimal characters"
[[ "$MF_SHORT_COMMIT" == "${MF_COMMIT:0:12}" ]] ||
    fail "manifest short_commit does not match the full commit"
[[ "$MF_SEQUENCE" =~ ^[1-9][0-9]*$ ]] ||
    fail "manifest sequence is not a positive integer"
[[ "$MF_TAG" == "${MF_SHORT_COMMIT}-r${MF_SEQUENCE}" ]] ||
    fail "manifest tag does not match short_commit and sequence"
[[ "$MF_PLATFORM" =~ ^[a-z0-9_]+/[a-z0-9_]+$ ]] ||
    fail "manifest platform must look like linux/amd64"
[[ "$MF_BACKEND_REF" == "localhost/sre-shop/backend:${MF_TAG}" ]] ||
    fail "manifest backend_ref does not match the release tag"
[[ "$MF_FRONTEND_REF" == "localhost/sre-shop/frontend:${MF_TAG}" ]] ||
    fail "manifest frontend_ref does not match the release tag"
[[ "$MF_BACKEND_IMAGE_ID" =~ ^sha256:[0-9a-f]{64}$ ]] ||
    fail "manifest backend_image_id is not a sha256 config digest"
[[ "$MF_FRONTEND_IMAGE_ID" =~ ^sha256:[0-9a-f]{64}$ ]] ||
    fail "manifest frontend_image_id is not a sha256 config digest"
[[ "$MF_BACKEND_IMAGE_ID" != "$MF_FRONTEND_IMAGE_ID" ]] ||
    fail "backend and frontend image IDs must differ"
[[ "$MF_ARCHIVE_SHA256" =~ ^[0-9a-f]{64}$ ]] ||
    fail "manifest archive_sha256 is not 64 lowercase hexadecimal characters"
[[ "$MF_ARCHIVE_NAME" =~ ^[A-Za-z0-9._-]+$ ]] ||
    fail "manifest archive_name contains unsupported characters"
[[ "$MF_ARCHIVE_NAME" == "$(basename -- "$archive_path")" ]] ||
    fail "manifest archive_name does not match the supplied archive filename"
[[ "$MF_BUILT_AT_UTC" =~ ^[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2}Z$ ]] ||
    fail "manifest built_at_utc is not an ISO-8601 UTC timestamp"

expected_checksum="${expected_checksum#sha256:}"
expected_checksum="${expected_checksum,,}"
[[ "$expected_checksum" =~ ^[0-9a-f]{64}$ ]] ||
    fail "--checksum must be 64 hexadecimal characters, optionally prefixed by sha256:"

actual_checksum="$(sha256sum -- "$archive_path" | awk '{print $1}')"
[[ "$actual_checksum" =~ ^[0-9a-f]{64}$ ]] ||
    fail "could not calculate archive SHA-256"
[[ "$actual_checksum" == "$expected_checksum" ]] ||
    fail "archive SHA-256 does not match the trusted S4 checksum"
[[ "$actual_checksum" == "$MF_ARCHIVE_SHA256" ]] ||
    fail "archive SHA-256 does not match the release manifest"

PYTHON_ARCHIVE_CHECK="$(cat <<'PY'
import hashlib
import json
import re
import sys
import tarfile

(
    archive_path,
    platform,
    backend_ref,
    backend_id,
    frontend_ref,
    frontend_id,
) = sys.argv[1:7]

MAX_METADATA_BYTES = 16 * 1024 * 1024
SHA256_RE = re.compile(r"^sha256:[0-9a-f]{64}$")
expected_refs = {backend_ref: backend_id, frontend_ref: frontend_id}
expected_os, expected_arch = platform.split("/", 1)


def die(message):
    print(f"archive preflight: {message}", file=sys.stderr)
    raise SystemExit(1)


def valid_sha256(value):
    return isinstance(value, str) and SHA256_RE.fullmatch(value) is not None


def parse_json(data, label):
    try:
        return json.loads(data)
    except (UnicodeDecodeError, json.JSONDecodeError) as exc:
        die(f"cannot parse {label} as JSON: {exc}")


def check_platform(config, ref):
    if not isinstance(config, dict):
        die(f"config for {ref} is not a JSON object")
    actual_os = config.get("os")
    actual_arch = config.get("architecture")
    if actual_os != expected_os or actual_arch != expected_arch:
        die(
            f"platform mismatch for {ref}: image is {actual_os}/{actual_arch}, "
            f"manifest expects {platform}"
        )


try:
    archive = tarfile.open(archive_path, "r:*")
except (OSError, tarfile.TarError) as exc:
    die(f"cannot open archive: {exc}")

with archive:
    def read_optional(name):
        member = None
        for candidate in (name, "./" + name):
            try:
                member = archive.getmember(candidate)
                break
            except KeyError:
                continue
        if member is None:
            return None
        if not member.isfile():
            die(f"archive member is not a regular file: {name}")
        if member.size > MAX_METADATA_BYTES:
            die(f"metadata member is too large: {name}")
        extracted = archive.extractfile(member)
        if extracted is None:
            die(f"cannot read archive member: {name}")
        data = extracted.read(MAX_METADATA_BYTES + 1)
        if len(data) > MAX_METADATA_BYTES:
            die(f"metadata member is too large: {name}")
        return data

    def read_required(name):
        data = read_optional(name)
        if data is None:
            die(f"archive member is missing: {name}")
        return data

    def check_config(config_bytes, expected_digest, ref):
        actual_digest = "sha256:" + hashlib.sha256(config_bytes).hexdigest()
        if actual_digest != expected_digest:
            die(
                f"config digest mismatch for {ref}: archive has {actual_digest}, "
                f"manifest expects {expected_digest}"
            )
        check_platform(parse_json(config_bytes, f"config for {ref}"), ref)
        return actual_digest

    legacy_manifest = read_optional("manifest.json")
    if legacy_manifest is not None:
        entries = parse_json(legacy_manifest, "manifest.json")
        if not isinstance(entries, list) or not entries:
            die("manifest.json is empty or not a list")
        found = {}
        for entry in entries:
            if not isinstance(entry, dict):
                die("manifest.json contains a non-object entry")
            tags = entry.get("RepoTags")
            config_path = entry.get("Config")
            if (
                not isinstance(tags, list)
                or len(tags) != 1
                or not isinstance(tags[0], str)
                or not isinstance(config_path, str)
            ):
                die("manifest.json entry must have exactly one tag and one config path")
            ref = tags[0]
            if ref not in expected_refs:
                die(f"archive contains unexpected image reference: {ref}")
            if ref in found:
                die(f"archive contains duplicate image reference: {ref}")
            config_bytes = read_required(config_path)
            found[ref] = check_config(config_bytes, expected_refs[ref], ref)
        if set(found) != set(expected_refs):
            die("archive does not contain both expected image references")
        print("archive_format=docker-archive")
    else:
        layout = read_optional("oci-layout")
        index_bytes = read_optional("index.json")
        if layout is None or index_bytes is None:
            die("archive is neither a Docker archive nor an OCI image layout")
        layout_doc = parse_json(layout, "oci-layout")
        if not isinstance(layout_doc, dict) or "imageLayoutVersion" not in layout_doc:
            die("oci-layout is invalid")
        index = parse_json(index_bytes, "index.json")
        descriptors = index.get("manifests") if isinstance(index, dict) else None
        if not isinstance(descriptors, list) or not descriptors:
            die("OCI index.json has no manifests")

        def read_blob(digest):
            if not valid_sha256(digest):
                die("OCI descriptor has an invalid sha256 digest")
            data = read_required("blobs/sha256/" + digest.split(":", 1)[1])
            actual = "sha256:" + hashlib.sha256(data).hexdigest()
            if actual != digest:
                die(f"OCI blob content does not match descriptor digest: {digest}")
            return data

        def descriptor_names(descriptor):
            annotations = descriptor.get("annotations")
            if not isinstance(annotations, dict):
                return set()
            names = set()
            for key in (
                "io.containerd.image.name",
                "org.opencontainers.image.ref.name",
            ):
                value = annotations.get(key)
                if isinstance(value, str) and value:
                    names.add(value)
            return names

        def resolve_image_descriptor(descriptor):
            current = descriptor
            for _ in range(4):
                data = read_blob(current.get("digest"))
                doc = parse_json(data, "OCI descriptor content")
                if not isinstance(doc, dict):
                    die("OCI descriptor content is not a JSON object")
                if isinstance(doc.get("manifests"), list):
                    matches = []
                    for child in doc["manifests"]:
                        child_platform = child.get("platform") if isinstance(child, dict) else None
                        if not isinstance(child_platform, dict):
                            continue
                        if (
                            child_platform.get("os") == expected_os
                            and child_platform.get("architecture") == expected_arch
                        ):
                            matches.append(child)
                    if len(matches) != 1:
                        die(
                            f"OCI index does not contain exactly one {platform} manifest"
                        )
                    current = matches[0]
                    continue
                config_descriptor = doc.get("config")
                if not isinstance(config_descriptor, dict):
                    die("OCI image manifest has no config descriptor")
                config_digest = config_descriptor.get("digest")
                if not valid_sha256(config_digest):
                    die("OCI image manifest has an invalid config digest")
                return config_digest, read_blob(config_digest)
            die("OCI index nesting is deeper than supported")

        found = {}
        for descriptor in descriptors:
            if not isinstance(descriptor, dict):
                die("OCI index contains a non-object descriptor")
            matched_refs = descriptor_names(descriptor) & set(expected_refs)
            if not matched_refs:
                continue
            if len(matched_refs) != 1:
                die("OCI descriptor is ambiguous for expected image references")
            ref = next(iter(matched_refs))
            if ref in found:
                die(f"OCI archive contains duplicate image reference: {ref}")
            config_digest, config_bytes = resolve_image_descriptor(descriptor)
            found[ref] = check_config(config_bytes, expected_refs[ref], ref)
            if config_digest != found[ref]:
                die(f"OCI config digest mismatch for {ref}")
        if set(found) != set(expected_refs):
            die("OCI archive does not contain both expected image references")
        print("archive_format=oci-archive")

    print(f"archive_platform={platform}")
    print(f"backend_config_digest={found[backend_ref]}")
    print(f"frontend_config_digest={found[frontend_ref]}")
PY
)"

"$python_bin" -c "$PYTHON_ARCHIVE_CHECK" \
    "$archive_path" "$MF_PLATFORM" \
    "$MF_BACKEND_REF" "$MF_BACKEND_IMAGE_ID" \
    "$MF_FRONTEND_REF" "$MF_FRONTEND_IMAGE_ID" >/dev/null

archive_bytes="$(stat -c '%s' -- "$archive_path")"
[[ "$archive_bytes" =~ ^[0-9]+$ ]] || fail "cannot determine archive size"
required_bytes=$((archive_bytes * 2 + MIN_HEADROOM_BYTES))
available_bytes="$(df -PB1 -- "$containerd_root" | awk 'NR == 2 { print $4 }')"
[[ "$available_bytes" =~ ^[0-9]+$ ]] ||
    fail "cannot determine free space for containerd root $containerd_root"
((available_bytes >= required_bytes)) ||
    fail "insufficient free space under $containerd_root: need $required_bytes bytes, have $available_bytes bytes"

for ref in "$MF_BACKEND_REF" "$MF_FRONTEND_REF"; do
    if grep -Fqx -- "$ref" <<<"$existing_images"; then
        fail "image tag already exists in containerd and will not be overwritten: $ref"
    fi
done

printf 'Importing %s into containerd namespace %s\n' "$MF_ARCHIVE_NAME" "$NAMESPACE"
if ! import_output="$(ctr -n "$NAMESPACE" images import "$archive_path" 2>&1)"; then
    printf '%s\n' "$import_output" >&2
    fail "ctr images import failed; no images were removed and no Kubernetes objects were changed"
fi
if [[ -n "$import_output" ]]; then
    printf '%s\n' "$import_output"
fi

images_table="$(ctr -n "$NAMESPACE" images ls)" ||
    fail "cannot list containerd images after import"

target_digest_for_ref() {
    local ref="$1"
    printf '%s\n' "$images_table" |
        awk -v ref="$ref" '$1 == ref { count++; digest = $3 } END { if (count == 1) print digest }'
}

backend_content_digest="$(target_digest_for_ref "$MF_BACKEND_REF")"
frontend_content_digest="$(target_digest_for_ref "$MF_FRONTEND_REF")"
[[ "$backend_content_digest" =~ ^sha256:[0-9a-f]{64}$ ]] ||
    fail "backend reference is missing or ambiguous in containerd after import: $MF_BACKEND_REF"
[[ "$frontend_content_digest" =~ ^sha256:[0-9a-f]{64}$ ]] ||
    fail "frontend reference is missing or ambiguous in containerd after import: $MF_FRONTEND_REF"

PYTHON_RESOLVE_TARGET="$(cat <<'PY'
import json
import re
import sys

platform = sys.argv[1]
expected_os, expected_arch = platform.split("/", 1)
SHA256_RE = re.compile(r"^sha256:[0-9a-f]{64}$")


def die(message):
    print(f"containerd verification: {message}", file=sys.stderr)
    raise SystemExit(1)


try:
    document = json.load(sys.stdin)
except json.JSONDecodeError as exc:
    die(f"cannot parse containerd content as JSON: {exc}")

if not isinstance(document, dict):
    die("containerd content is not a JSON object")

if isinstance(document.get("manifests"), list):
    matches = []
    for child in document["manifests"]:
        if not isinstance(child, dict):
            continue
        child_platform = child.get("platform")
        if not isinstance(child_platform, dict):
            continue
        if (
            child_platform.get("os") == expected_os
            and child_platform.get("architecture") == expected_arch
        ):
            matches.append(child)
    if len(matches) != 1:
        die(f"OCI index does not contain exactly one {platform} manifest")
    digest = matches[0].get("digest")
    if not isinstance(digest, str) or SHA256_RE.fullmatch(digest) is None:
        die("selected OCI manifest has an invalid digest")
    print("manifest=" + digest)
else:
    config = document.get("config")
    digest = config.get("digest") if isinstance(config, dict) else None
    if not isinstance(digest, str) or SHA256_RE.fullmatch(digest) is None:
        die("image manifest has no valid config digest")
    print("config=" + digest)
PY
)"

PYTHON_CONFIG_DIGEST="$(cat <<'PY'
import json
import re
import sys

SHA256_RE = re.compile(r"^sha256:[0-9a-f]{64}$")

try:
    document = json.load(sys.stdin)
except json.JSONDecodeError as exc:
    print(f"containerd verification: cannot parse image manifest as JSON: {exc}", file=sys.stderr)
    raise SystemExit(1)

config = document.get("config") if isinstance(document, dict) else None
digest = config.get("digest") if isinstance(config, dict) else None
if not isinstance(digest, str) or SHA256_RE.fullmatch(digest) is None:
    print("containerd verification: image manifest has no valid config digest", file=sys.stderr)
    raise SystemExit(1)
print(digest)
PY
)"

resolve_config_digest() {
    local target_digest="$1"
    local resolution
    resolution="$(
        ctr -n "$NAMESPACE" content get "$target_digest" |
            "$python_bin" -c "$PYTHON_RESOLVE_TARGET" "$MF_PLATFORM"
    )" || return 1
    case "$resolution" in
        config=*)
            printf '%s\n' "${resolution#config=}"
            ;;
        manifest=*)
            local manifest_digest="${resolution#manifest=}"
            ctr -n "$NAMESPACE" content get "$manifest_digest" |
                "$python_bin" -c "$PYTHON_CONFIG_DIGEST" || return 1
            ;;
        *)
            return 1
            ;;
    esac
}

backend_actual_config="$(resolve_config_digest "$backend_content_digest")" ||
    fail "cannot resolve backend config digest from containerd content"
frontend_actual_config="$(resolve_config_digest "$frontend_content_digest")" ||
    fail "cannot resolve frontend config digest from containerd content"

[[ "$backend_actual_config" == "$MF_BACKEND_IMAGE_ID" ]] ||
    fail "backend config digest mismatch after import: manifest $MF_BACKEND_IMAGE_ID, containerd $backend_actual_config; imported content remains and must not be deployed"
[[ "$frontend_actual_config" == "$MF_FRONTEND_IMAGE_ID" ]] ||
    fail "frontend config digest mismatch after import: manifest $MF_FRONTEND_IMAGE_ID, containerd $frontend_actual_config; imported content remains and must not be deployed"
[[ "$backend_content_digest" != "$backend_actual_config" ]] ||
    fail "backend containerd content digest unexpectedly equals the config digest"
[[ "$frontend_content_digest" != "$frontend_actual_config" ]] ||
    fail "frontend containerd content digest unexpectedly equals the config digest"

cat <<EOF
import_result=IMPORTED_VERIFIED
commit=$MF_COMMIT
platform=$MF_PLATFORM
tag=$MF_TAG
archive_name=$MF_ARCHIVE_NAME
archive_sha256=$actual_checksum
backend_ref=$MF_BACKEND_REF
backend_image_id=$MF_BACKEND_IMAGE_ID
backend_content_digest=$backend_content_digest
frontend_ref=$MF_FRONTEND_REF
frontend_image_id=$MF_FRONTEND_IMAGE_ID
frontend_content_digest=$frontend_content_digest
note=content digest is the containerd image target digest; image ID is the config digest; no cleanup or cluster operation was performed
EOF
