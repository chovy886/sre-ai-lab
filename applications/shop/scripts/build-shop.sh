#!/usr/bin/env bash
# Build backend and frontend images from one pushed, committed Git tree, then
# export one Docker archive and its release manifest. Run on the S4 build host.
set -Eeuo pipefail

fail() {
    printf 'ERROR: %s\n' "$*" >&2
    exit 1
}

usage() {
    cat <<'EOF'
Usage:
  build-shop.sh --commit <commit> --sequence <positive-int> \
    --platform <os/arch> --output-dir <directory-outside-repository>

The script builds backend then frontend sequentially. It never reads the
application's .env, never touches Docker Compose, and writes the archive and
manifest outside the repository. Both image tags must be unused.
EOF
}

script_dir="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd -P)"
repo_root="$(git -C "$script_dir" rev-parse --show-toplevel 2>/dev/null)" ||
    fail "build-shop.sh must run from a checkout of the Git repository"
repo_root="$(cd -- "$repo_root" && pwd -P)"

commit_arg=""
sequence=""
platform=""
output_dir=""

while (($# > 0)); do
    case "$1" in
        --commit)
            (($# >= 2)) || fail "--commit requires a value"
            commit_arg="$2"
            shift 2
            ;;
        --sequence)
            (($# >= 2)) || fail "--sequence requires a value"
            sequence="$2"
            shift 2
            ;;
        --platform)
            (($# >= 2)) || fail "--platform requires a value"
            platform="$2"
            shift 2
            ;;
        --output-dir)
            (($# >= 2)) || fail "--output-dir requires a value"
            output_dir="$2"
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

[[ -n "$commit_arg" ]] || fail "--commit is required"
[[ -n "$sequence" ]] || fail "--sequence is required"
[[ -n "$platform" ]] || fail "--platform is required"
[[ -n "$output_dir" ]] || fail "--output-dir is required"
[[ "$sequence" =~ ^[1-9][0-9]*$ ]] ||
    fail "--sequence must be a positive integer without leading zeroes"
[[ "$platform" =~ ^[a-z0-9_]+/[a-z0-9_]+$ ]] ||
    fail "--platform must look like linux/amd64"
[[ "$platform" == linux/* ]] ||
    fail "only Linux target platforms are supported by the shop container images"

host_arch="$(uname -m)"
case "$host_arch" in
    x86_64|amd64) host_arch="amd64" ;;
    aarch64|arm64) host_arch="arm64" ;;
    *) fail "unsupported build host architecture: $host_arch" ;;
esac
target_arch="${platform#*/}"
[[ "$target_arch" == "$host_arch" ]] ||
    fail "target platform $platform differs from build host architecture $host_arch; cross-architecture builds are not enabled"

for tool in git docker tar sha256sum awk date mktemp; do
    command -v "$tool" >/dev/null 2>&1 || fail "required command is missing: $tool"
done

python_bin=""
if command -v python3 >/dev/null 2>&1; then
    python_bin="python3"
elif command -v python >/dev/null 2>&1 &&
    python -c 'import sys; raise SystemExit(0 if sys.version_info[0] == 3 else 1)' >/dev/null 2>&1; then
    python_bin="python"
else
    fail "Python 3 is required to inspect exported image archive metadata"
fi

docker version >/dev/null 2>&1 || fail "Docker daemon is not available"

full_commit="$(git -C "$repo_root" rev-parse --verify --quiet "${commit_arg}^{commit}")" ||
    fail "cannot resolve commit: $commit_arg"
[[ "$full_commit" =~ ^[0-9a-f]{40}$ ]] ||
    fail "resolved commit is not a full 40-character SHA-1: $full_commit"

remote_refs="$(git -C "$repo_root" for-each-ref --contains "$full_commit" \
    --format='%(refname)' refs/remotes/)"
[[ -n "$remote_refs" ]] ||
    fail "commit $full_commit is not contained in any locally known remote-tracking branch; fetch after pushing"

short_commit="$(git -C "$repo_root" rev-parse --short=12 "$full_commit")"
[[ "$short_commit" =~ ^[0-9a-f]{12}$ ]] ||
    fail "short commit is not a 12-character hexadecimal prefix: $short_commit"

tag="${short_commit}-r${sequence}"
backend_ref="localhost/sre-shop/backend:${tag}"
frontend_ref="localhost/sre-shop/frontend:${tag}"

mkdir -p -- "$output_dir" || fail "cannot create output directory: $output_dir"
output_abs="$(cd -- "$output_dir" && pwd -P)"
case "${output_abs%/}/" in
    "${repo_root%/}/"*)
        fail "output directory must be outside the Git repository: $output_abs"
        ;;
esac

platform_slug="${platform//\//-}"
archive_file="$output_abs/shop-${short_commit}-r${sequence}-${platform_slug}.tar"
manifest_file="${archive_file%.tar}.manifest"

for existing_path in "$archive_file" "$manifest_file"; do
    [[ ! -e "$existing_path" ]] ||
        fail "refusing to overwrite existing release artifact: $existing_path"
done

for ref in "$backend_ref" "$frontend_ref"; do
    if docker image inspect "$ref" >/dev/null 2>&1; then
        fail "image tag already exists and cannot be reused: $ref"
    fi
done

git -C "$repo_root" cat-file -e "${full_commit}:applications/shop/backend/Dockerfile" 2>/dev/null ||
    fail "commit $full_commit does not contain applications/shop/backend/Dockerfile"
git -C "$repo_root" cat-file -e "${full_commit}:applications/shop/frontend/Dockerfile" 2>/dev/null ||
    fail "commit $full_commit does not contain applications/shop/frontend/Dockerfile"

workdir="$(mktemp -d "${TMPDIR:-/tmp}/sre-shop-build.XXXXXX")"
archive_tmp=""
manifest_tmp=""

cleanup() {
    if [[ -n "$archive_tmp" && -e "$archive_tmp" ]]; then
        rm -f -- "$archive_tmp"
    fi
    if [[ -n "$manifest_tmp" && -e "$manifest_tmp" ]]; then
        rm -f -- "$manifest_tmp"
    fi
    if [[ -n "$workdir" && -d "$workdir" ]]; then
        rm -rf -- "$workdir"
    fi
}
trap cleanup EXIT

git -C "$repo_root" archive --format=tar "$full_commit" \
    applications/shop/backend applications/shop/frontend |
    tar -x -C "$workdir"

printf 'Building backend %s for %s\n' "$backend_ref" "$platform"
docker build --platform "$platform" --tag "$backend_ref" \
    "$workdir/applications/shop/backend"

printf 'Building frontend %s for %s\n' "$frontend_ref" "$platform"
docker build --platform "$platform" --tag "$frontend_ref" \
    "$workdir/applications/shop/frontend"

backend_runtime_id="$(docker image inspect --format '{{.Id}}' "$backend_ref")"
frontend_runtime_id="$(docker image inspect --format '{{.Id}}' "$frontend_ref")"
backend_image_platform="$(docker image inspect --format '{{.Os}}/{{.Architecture}}' "$backend_ref")"
frontend_image_platform="$(docker image inspect --format '{{.Os}}/{{.Architecture}}' "$frontend_ref")"

[[ "$backend_runtime_id" =~ ^sha256:[0-9a-f]{64}$ ]] ||
    fail "backend Docker image ID is not a sha256 digest: $backend_runtime_id"
[[ "$frontend_runtime_id" =~ ^sha256:[0-9a-f]{64}$ ]] ||
    fail "frontend Docker image ID is not a sha256 digest: $frontend_runtime_id"
[[ "$backend_image_platform" == "$platform" ]] ||
    fail "backend image platform $backend_image_platform does not match $platform"
[[ "$frontend_image_platform" == "$platform" ]] ||
    fail "frontend image platform $frontend_image_platform does not match $platform"

archive_tmp="$(mktemp "$output_abs/.shop-archive.XXXXXX")"
manifest_tmp="$(mktemp "$output_abs/.shop-manifest.XXXXXX")"

docker save --output "$archive_tmp" "$backend_ref" "$frontend_ref"
[[ -s "$archive_tmp" ]] || fail "docker save produced an empty archive"

archive_members="$(tar -tf "$archive_tmp")"
if ! grep -Fqx 'manifest.json' <<<"$archive_members" &&
    ! grep -Fqx 'index.json' <<<"$archive_members"; then
    fail "exported archive has neither manifest.json nor an OCI index.json"
fi

PYTHON_ARCHIVE_IDENTITIES="$(cat <<'PY'
import hashlib
import json
import re
import sys
import tarfile

archive_path, expected_platform, backend_ref, frontend_ref = sys.argv[1:5]
expected_refs = {backend_ref, frontend_ref}
expected_os, expected_arch = expected_platform.split("/", 1)
SHA256_RE = re.compile(r"^sha256:[0-9a-f]{64}$")


def die(message):
    print(f"archive metadata: {message}", file=sys.stderr)
    raise SystemExit(1)


def parse_json(data, label):
    try:
        return json.loads(data)
    except (UnicodeDecodeError, json.JSONDecodeError) as exc:
        die(f"cannot parse {label} as JSON: {exc}")


def validate_config(config_bytes, ref):
    digest = "sha256:" + hashlib.sha256(config_bytes).hexdigest()
    config = parse_json(config_bytes, f"config for {ref}")
    if not isinstance(config, dict):
        die(f"config for {ref} is not a JSON object")
    actual_platform = f"{config.get('os')}/{config.get('architecture')}"
    if actual_platform != expected_platform:
        die(f"platform mismatch for {ref}: {actual_platform} != {expected_platform}")
    return digest


try:
    archive = tarfile.open(archive_path, "r:*")
except (OSError, tarfile.TarError) as exc:
    die(f"cannot open exported archive: {exc}")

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
        extracted = archive.extractfile(member)
        if extracted is None:
            die(f"cannot read archive member: {name}")
        return extracted.read()

    def read_required(name):
        data = read_optional(name)
        if data is None:
            die(f"archive member is missing: {name}")
        return data

    found = {}
    legacy_manifest = read_optional("manifest.json")
    if legacy_manifest is not None:
        entries = parse_json(legacy_manifest, "manifest.json")
        if not isinstance(entries, list) or not entries:
            die("manifest.json is empty or not a list")
        for entry in entries:
            tags = entry.get("RepoTags") if isinstance(entry, dict) else None
            config_path = entry.get("Config") if isinstance(entry, dict) else None
            if (
                not isinstance(tags, list)
                or len(tags) != 1
                or not isinstance(tags[0], str)
                or not isinstance(config_path, str)
            ):
                die("manifest.json entry must have one tag and one config path")
            ref = tags[0]
            if ref not in expected_refs:
                die(f"exported archive contains unexpected reference: {ref}")
            if ref in found:
                die(f"exported archive contains duplicate reference: {ref}")
            found[ref] = validate_config(read_required(config_path), ref)
    else:
        index_bytes = read_optional("index.json")
        layout_bytes = read_optional("oci-layout")
        if index_bytes is None or layout_bytes is None:
            die("exported archive is neither a Docker archive nor an OCI layout")
        index = parse_json(index_bytes, "index.json")
        descriptors = index.get("manifests") if isinstance(index, dict) else None
        if not isinstance(descriptors, list) or not descriptors:
            die("OCI index.json has no manifests")

        def read_blob(digest):
            if not isinstance(digest, str) or SHA256_RE.fullmatch(digest) is None:
                die("OCI descriptor has an invalid digest")
            data = read_required("blobs/sha256/" + digest.split(":", 1)[1])
            actual = "sha256:" + hashlib.sha256(data).hexdigest()
            if actual != digest:
                die(f"OCI blob content does not match digest: {digest}")
            return data

        def descriptor_names(descriptor):
            annotations = descriptor.get("annotations")
            if not isinstance(annotations, dict):
                return set()
            names = set()
            for key in ("io.containerd.image.name", "org.opencontainers.image.ref.name"):
                value = annotations.get(key)
                if isinstance(value, str) and value:
                    names.add(value)
            return names

        def resolve_descriptor(descriptor):
            current = descriptor
            for _ in range(4):
                document = parse_json(read_blob(current.get("digest")), "OCI descriptor content")
                if not isinstance(document, dict):
                    die("OCI descriptor content is not a JSON object")
                if isinstance(document.get("manifests"), list):
                    matches = []
                    for child in document["manifests"]:
                        child_platform = child.get("platform") if isinstance(child, dict) else None
                        if isinstance(child_platform, dict) and (
                            child_platform.get("os") == expected_os
                            and child_platform.get("architecture") == expected_arch
                        ):
                            matches.append(child)
                    if len(matches) != 1:
                        die(f"OCI index has no unique {expected_platform} manifest")
                    current = matches[0]
                    continue
                config_descriptor = document.get("config")
                config_digest = (
                    config_descriptor.get("digest")
                    if isinstance(config_descriptor, dict)
                    else None
                )
                if not isinstance(config_digest, str) or SHA256_RE.fullmatch(config_digest) is None:
                    die("OCI image manifest has an invalid config digest")
                return read_blob(config_digest)
            die("OCI index nesting is deeper than supported")

        for descriptor in descriptors:
            if not isinstance(descriptor, dict):
                die("OCI index contains a non-object descriptor")
            matched_refs = descriptor_names(descriptor) & expected_refs
            if not matched_refs:
                continue
            if len(matched_refs) != 1:
                die("OCI descriptor is ambiguous for expected references")
            ref = next(iter(matched_refs))
            if ref in found:
                die(f"exported archive contains duplicate reference: {ref}")
            found[ref] = validate_config(resolve_descriptor(descriptor), ref)

    if set(found) != expected_refs:
        die("exported archive does not contain both expected image references")

    if found[backend_ref] == found[frontend_ref]:
        die("backend and frontend unexpectedly have the same config digest")

    print(f"backend_config_digest={found[backend_ref]}")
    print(f"frontend_config_digest={found[frontend_ref]}")
PY
)"

archive_identities="$("$python_bin" -c "$PYTHON_ARCHIVE_IDENTITIES" \
    "$archive_tmp" "$platform" "$backend_ref" "$frontend_ref")" ||
    fail "cannot derive verified image config digests from exported archive"

archive_identity_value() {
    local key="$1"
    printf '%s\n' "$archive_identities" |
        awk -v key="$key" '
            index($0, key "=") == 1 {
                print substr($0, length(key) + 2)
                exit
            }
        '
}

backend_image_id="$(archive_identity_value backend_config_digest)"
frontend_image_id="$(archive_identity_value frontend_config_digest)"
[[ "$backend_image_id" =~ ^sha256:[0-9a-f]{64}$ ]] ||
    fail "backend archive config digest is invalid: $backend_image_id"
[[ "$frontend_image_id" =~ ^sha256:[0-9a-f]{64}$ ]] ||
    fail "frontend archive config digest is invalid: $frontend_image_id"
[[ "$backend_image_id" != "$frontend_image_id" ]] ||
    fail "backend and frontend unexpectedly have the same config digest"

archive_sha256="$(sha256sum -- "$archive_tmp" | awk '{print $1}')"
[[ "$archive_sha256" =~ ^[0-9a-f]{64}$ ]] ||
    fail "could not calculate archive SHA-256"

built_at_utc="$(date -u +%Y-%m-%dT%H:%M:%SZ)"
cat >"$manifest_tmp" <<EOF
format=shop-offline-release-v1
commit=$full_commit
short_commit=$short_commit
sequence=$sequence
tag=$tag
platform=$platform
archive_name=$(basename -- "$archive_file")
archive_sha256=$archive_sha256
backend_ref=$backend_ref
backend_image_id=$backend_image_id
frontend_ref=$frontend_ref
frontend_image_id=$frontend_image_id
built_at_utc=$built_at_utc
EOF

mv -- "$archive_tmp" "$archive_file"
archive_tmp=""
mv -- "$manifest_tmp" "$manifest_file"
manifest_tmp=""

cat <<EOF
build_result=SUCCESS
commit=$full_commit
platform=$platform
tag=$tag
archive_name=$(basename -- "$archive_file")
archive_sha256=$archive_sha256
backend_ref=$backend_ref
backend_image_id=$backend_image_id
frontend_ref=$frontend_ref
frontend_image_id=$frontend_image_id
archive_path=$archive_file
manifest_path=$manifest_file
EOF

if [[ "$backend_runtime_id" != "$backend_image_id" ]]; then
    printf 'NOTE: Docker reported backend image ID %s; release manifest records archive config digest %s\n' \
        "$backend_runtime_id" "$backend_image_id" >&2
fi
if [[ "$frontend_runtime_id" != "$frontend_image_id" ]]; then
    printf 'NOTE: Docker reported frontend image ID %s; release manifest records archive config digest %s\n' \
        "$frontend_runtime_id" "$frontend_image_id" >&2
fi
