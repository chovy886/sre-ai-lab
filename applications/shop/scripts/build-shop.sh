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

backend_image_id="$(docker image inspect --format '{{.Id}}' "$backend_ref")"
frontend_image_id="$(docker image inspect --format '{{.Id}}' "$frontend_ref")"
backend_image_platform="$(docker image inspect --format '{{.Os}}/{{.Architecture}}' "$backend_ref")"
frontend_image_platform="$(docker image inspect --format '{{.Os}}/{{.Architecture}}' "$frontend_ref")"

[[ "$backend_image_id" =~ ^sha256:[0-9a-f]{64}$ ]] ||
    fail "backend image ID is not a sha256 config digest: $backend_image_id"
[[ "$frontend_image_id" =~ ^sha256:[0-9a-f]{64}$ ]] ||
    fail "frontend image ID is not a sha256 config digest: $frontend_image_id"
[[ "$backend_image_id" != "$frontend_image_id" ]] ||
    fail "backend and frontend unexpectedly have the same image ID"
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
