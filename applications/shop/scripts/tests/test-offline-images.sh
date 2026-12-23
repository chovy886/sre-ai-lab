#!/usr/bin/env bash
# Offline delivery regression tests using only fake Docker and ctr executables.
set -Eeuo pipefail

script_dir="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd -P)"
repo_root="$(cd -- "$script_dir/../../.." && pwd -P)"
build_script="$script_dir/build-shop.sh"
import_script="$script_dir/import-shop.sh"

if command -v python3 >/dev/null 2>&1; then
    python_bin="$(command -v python3)"
elif command -v python >/dev/null 2>&1; then
    python_bin="$(command -v python)"
else
    echo "Python 3 is required for the offline delivery tests" >&2
    exit 1
fi

workdir="$(mktemp -d "${TMPDIR:-/tmp}/sre-shop-offline-tests.XXXXXX")"
trap 'rm -rf -- "$workdir"' EXIT

fakebin="$workdir/fakebin"
lowspacebin="$workdir/lowspacebin"
logs="$workdir/logs"
mkdir -p "$fakebin" "$lowspacebin" "$logs" "$workdir/containerd"

cat >"$fakebin/docker" <<EOF
#!/usr/bin/env bash
exec "$python_bin" "$script_dir/tests/fake_docker.py" "\$@"
EOF
cat >"$fakebin/ctr" <<EOF
#!/usr/bin/env bash
exec "$python_bin" "$script_dir/tests/fake_ctr.py" "\$@"
EOF
cat >"$lowspacebin/df" <<'EOF'
#!/usr/bin/env bash
printf 'Filesystem 1B-blocks Used Available Capacity Mounted on\n'
printf '/dev/fake 1000000000 999999999 1 100%% /fake\n'
EOF
chmod +x "$fakebin/docker" "$fakebin/ctr" "$lowspacebin/df"

export PATH="$fakebin:$PATH"
export FAKE_DOCKER_STATE="$workdir/docker-state"

passes=0

pass() {
    passes=$((passes + 1))
    printf 'PASS %s\n' "$1"
}

assert_contains() {
    local file="$1" expected="$2"
    if ! grep -Fq -- "$expected" "$file"; then
        printf 'assertion failed: %s must contain %s\n' "$file" "$expected" >&2
        sed -n '1,160p' "$file" >&2
        exit 1
    fi
}

assert_not_contains() {
    local file="$1" unexpected="$2"
    if grep -Fq -- "$unexpected" "$file"; then
        printf 'assertion failed: %s must not contain %s\n' "$file" "$unexpected" >&2
        sed -n '1,160p' "$file" >&2
        exit 1
    fi
}

run_expect() {
    local expected_status="$1" log="$2" name="$3"
    shift 3
    local status=0
    "$@" >"$log" 2>&1 || status=$?
    if [[ "$status" -ne "$expected_status" ]]; then
        printf 'FAIL %s: expected exit %s, got %s\n' "$name" "$expected_status" "$status" >&2
        sed -n '1,200p' "$log" >&2
        exit 1
    fi
}

manifest_value() {
    local key="$1" file="$2"
    awk -v key="$key" '
        index($0, key "=") == 1 { print substr($0, length(key) + 2); exit }
    ' "$file"
}

import_call_count() {
    local file="$1"
    if [[ ! -f "$file" ]]; then
        printf '0\n'
        return
    fi
    grep -c '^images import ' "$file" || true
}

bash -n "$build_script"
bash -n "$import_script"
pass "Bash syntax"

fixture="$workdir/fixture-repo"
mkdir -p "$fixture/applications/shop/scripts" \
    "$fixture/applications/shop/backend" \
    "$fixture/applications/shop/frontend"
cp "$build_script" "$script_dir/import-shop.sh" "$fixture/applications/shop/scripts/"
printf 'FROM scratch\n' >"$fixture/applications/shop/backend/Dockerfile"
printf 'FROM scratch\n' >"$fixture/applications/shop/frontend/Dockerfile"
printf 'FAKE_SECRET_SHOULD_NOT_BE_PACKAGED\n' >"$fixture/applications/shop/.env"

git -C "$fixture" init -q
git -C "$fixture" config user.name "Offline Test"
git -C "$fixture" config user.email "offline-test@example.invalid"
git -C "$fixture" add applications/shop/backend applications/shop/frontend applications/shop/scripts
git -C "$fixture" commit -q -m "fixture release"
fixture_commit="$(git -C "$fixture" rev-parse HEAD)"
git -C "$fixture" update-ref refs/remotes/origin/main "$fixture_commit"

release="$workdir/release"
build_log="$logs/build-success.log"
run_expect 0 "$build_log" "build success" \
    "$fixture/applications/shop/scripts/build-shop.sh" \
    --commit "$fixture_commit" --sequence 1 --platform linux/amd64 --output-dir "$release"
assert_contains "$build_log" "build_result=SUCCESS"

manifest="$release/shop-${fixture_commit:0:12}-r1-linux-amd64.manifest"
[[ -f "$manifest" ]] || {
    echo "manifest was not created: $manifest" >&2
    exit 1
}
archive_name="$(manifest_value archive_name "$manifest")"
archive="$release/$archive_name"
[[ -f "$archive" ]] || {
    echo "archive was not created: $archive" >&2
    exit 1
}
archive_sha256="$(sha256sum -- "$archive" | awk '{print $1}')"
[[ "$archive_sha256" == "$(manifest_value archive_sha256 "$manifest")" ]] || {
    echo "manifest archive_sha256 mismatch" >&2
    exit 1
}
[[ "$(manifest_value commit "$manifest")" == "$fixture_commit" ]] || {
    echo "manifest full commit mismatch" >&2
    exit 1
}
[[ "$(manifest_value platform "$manifest")" == "linux/amd64" ]] || {
    echo "manifest platform mismatch" >&2
    exit 1
}
if tar -tf "$archive" | grep -Fq '.env'; then
    echo "archive unexpectedly contains .env" >&2
    exit 1
fi
manifest_backend_ref="$(manifest_value backend_ref "$manifest")"
manifest_frontend_ref="$(manifest_value frontend_ref "$manifest")"
manifest_backend_id="$(manifest_value backend_image_id "$manifest")"
manifest_frontend_id="$(manifest_value frontend_image_id "$manifest")"
"$python_bin" - "$FAKE_DOCKER_STATE/state.json" \
    "$manifest_backend_ref" "$manifest_backend_id" \
    "$manifest_frontend_ref" "$manifest_frontend_id" <<'PY'
import json
import sys

state = json.load(open(sys.argv[1], encoding="utf-8"))
assert state["build_order"] == ["backend", "frontend"], state["build_order"]
for ref, manifest_id in ((sys.argv[2], sys.argv[3]), (sys.argv[4], sys.argv[5])):
    image = state["images"][ref]
    assert image["id"] != image["config_digest"], "fixture must model Docker 29 ID semantics"
    assert manifest_id == image["config_digest"], (ref, manifest_id, image["config_digest"])
    assert manifest_id != image["id"], (ref, manifest_id, image["id"])
PY
pass "build success, archive config digests not Docker runtime IDs, sequential builds, no .env"

reuse_log="$logs/build-tag-reuse.log"
run_expect 1 "$reuse_log" "build tag reuse" \
    "$fixture/applications/shop/scripts/build-shop.sh" \
    --commit "$fixture_commit" --sequence 1 --platform linux/amd64 \
    --output-dir "$workdir/release-reuse"
assert_contains "$reuse_log" "image tag already exists"

inside_log="$logs/build-inside-repo.log"
run_expect 1 "$inside_log" "build output inside repository" \
    "$fixture/applications/shop/scripts/build-shop.sh" \
    --commit "$fixture_commit" --sequence 2 --platform linux/amd64 \
    --output-dir "$fixture/output"
assert_contains "$inside_log" "outside the Git repository"
pass "build rejects tag reuse and repository-local output"

git -C "$fixture" config user.name "Offline Test"
git -C "$fixture" config user.email "offline-test@example.invalid"
printf '# unpushed fixture change\n' >>"$fixture/applications/shop/backend/Dockerfile"
git -C "$fixture" add applications/shop/backend/Dockerfile
git -C "$fixture" commit -q -m "unpushed fixture commit"
unpushed_commit="$(git -C "$fixture" rev-parse HEAD)"
unpushed_log="$logs/build-unpushed.log"
run_expect 1 "$unpushed_log" "build rejects unpushed commit" \
    "$fixture/applications/shop/scripts/build-shop.sh" \
    --commit "$unpushed_commit" --sequence 2 --platform linux/amd64 \
    --output-dir "$workdir/release-unpushed"
assert_contains "$unpushed_log" "not contained in any locally known remote-tracking branch"
pass "build rejects commit not contained in remote-tracking refs"

success_state="$workdir/ctr-success"
success_calls="$success_state/calls.log"
success_log="$logs/import-success.log"
run_expect 0 "$success_log" "import success" \
    env FAKE_CTR_STATE="$success_state" FAKE_CTR_CALL_LOG="$success_calls" \
    "$import_script" --archive "$archive" --manifest "$manifest" \
    --checksum "$archive_sha256" --containerd-root "$workdir/containerd"
assert_contains "$success_log" "import_result=IMPORTED_VERIFIED"
assert_contains "$success_log" "backend_ref=localhost/sre-shop/backend:${fixture_commit:0:12}-r1"
assert_contains "$success_log" "frontend_ref=localhost/sre-shop/frontend:${fixture_commit:0:12}-r1"
backend_config="$(manifest_value backend_image_id "$manifest")"
backend_content="$(manifest_value backend_content_digest "$success_log")"
[[ "$backend_content" =~ ^sha256:[0-9a-f]{64}$ ]] || {
    echo "backend content digest was not recorded" >&2
    exit 1
}
[[ "$backend_content" != "$backend_config" ]] || {
    echo "content digest and config digest unexpectedly match" >&2
    exit 1
}
[[ "$(import_call_count "$success_calls")" == "1" ]] || {
    echo "import success did not call ctr images import exactly once" >&2
    exit 1
}
pass "import success, distinct config/content digests, one ctr import call"

conflict_log="$logs/import-tag-conflict.log"
run_expect 1 "$conflict_log" "import tag conflict" \
    env FAKE_CTR_STATE="$success_state" FAKE_CTR_CALL_LOG="$success_calls" \
    "$import_script" --archive "$archive" --manifest "$manifest" \
    --checksum "$archive_sha256" --containerd-root "$workdir/containerd"
assert_contains "$conflict_log" "image tag already exists in containerd"
[[ "$(import_call_count "$success_calls")" == "1" ]] || {
    echo "tag conflict incorrectly invoked ctr images import" >&2
    exit 1
}
pass "tag conflict stops before ctr images import"

wrong_checksum="$(printf '0%.0s' {1..64})"
checksum_state="$workdir/ctr-checksum"
checksum_calls="$checksum_state/calls.log"
checksum_log="$logs/import-checksum.log"
run_expect 1 "$checksum_log" "checksum failure" \
    env FAKE_CTR_STATE="$checksum_state" FAKE_CTR_CALL_LOG="$checksum_calls" \
    "$import_script" --archive "$archive" --manifest "$manifest" \
    --checksum "$wrong_checksum" --containerd-root "$workdir/containerd"
assert_contains "$checksum_log" "does not match the trusted S4 checksum"
[[ "$(import_call_count "$checksum_calls")" == "0" ]] || {
    echo "checksum failure incorrectly invoked ctr images import" >&2
    exit 1
}
pass "archive checksum mismatch stops before import"

tampered_platform="$workdir/tampered-platform.manifest"
sed 's/^platform=.*/platform=linux\/arm64/' "$manifest" >"$tampered_platform"
platform_state="$workdir/ctr-platform"
platform_calls="$platform_state/calls.log"
platform_log="$logs/import-platform.log"
run_expect 1 "$platform_log" "platform mismatch" \
    env FAKE_CTR_STATE="$platform_state" FAKE_CTR_CALL_LOG="$platform_calls" \
    "$import_script" --archive "$archive" --manifest "$tampered_platform" \
    --checksum "$archive_sha256" --containerd-root "$workdir/containerd"
assert_contains "$platform_log" "platform mismatch"
[[ "$(import_call_count "$platform_calls")" == "0" ]] || {
    echo "platform mismatch incorrectly invoked ctr images import" >&2
    exit 1
}
pass "platform mismatch stops before import"

tampered_id="$workdir/tampered-image-id.manifest"
sed "s/^backend_image_id=.*/backend_image_id=$backend_content/" \
    "$manifest" >"$tampered_id"
id_state="$workdir/ctr-image-id"
id_calls="$id_state/calls.log"
id_log="$logs/import-image-id.log"
run_expect 1 "$id_log" "image id vs content digest" \
    env FAKE_CTR_STATE="$id_state" FAKE_CTR_CALL_LOG="$id_calls" \
    "$import_script" --archive "$archive" --manifest "$tampered_id" \
    --checksum "$archive_sha256" --containerd-root "$workdir/containerd"
assert_contains "$id_log" "config digest mismatch"
[[ "$(import_call_count "$id_calls")" == "0" ]] || {
    echo "config digest mismatch incorrectly invoked ctr images import" >&2
    exit 1
}
pass "config digest is not interchangeable with containerd content digest"

missing_state="$workdir/ctr-missing"
missing_calls="$missing_state/calls.log"
missing_log="$logs/import-missing-archive.log"
run_expect 1 "$missing_log" "missing archive" \
    env FAKE_CTR_STATE="$missing_state" FAKE_CTR_CALL_LOG="$missing_calls" \
    "$import_script" --archive "$workdir/does-not-exist.tar" --manifest "$manifest" \
    --checksum "$archive_sha256" --containerd-root "$workdir/containerd"
assert_contains "$missing_log" "archive is missing"
[[ "$(import_call_count "$missing_calls")" == "0" ]] || {
    echo "missing archive incorrectly invoked ctr images import" >&2
    exit 1
}
pass "missing archive stops before import"

space_state="$workdir/ctr-space"
space_calls="$space_state/calls.log"
space_log="$logs/import-space.log"
run_expect 1 "$space_log" "insufficient space" \
    env PATH="$lowspacebin:$PATH" FAKE_CTR_STATE="$space_state" \
    FAKE_CTR_CALL_LOG="$space_calls" \
    "$import_script" --archive "$archive" --manifest "$manifest" \
    --checksum "$archive_sha256" --containerd-root "$workdir/containerd"
assert_contains "$space_log" "insufficient free space"
[[ "$(import_call_count "$space_calls")" == "0" ]] || {
    echo "insufficient space incorrectly invoked ctr images import" >&2
    exit 1
}
pass "insufficient containerd space stops before import"

failed_state="$workdir/ctr-import-failure"
failed_calls="$failed_state/calls.log"
failed_log="$logs/import-ctr-failure.log"
run_expect 1 "$failed_log" "ctr import failure" \
    env FAKE_CTR_STATE="$failed_state" FAKE_CTR_CALL_LOG="$failed_calls" \
    FAKE_CTR_FAIL_IMPORT=1 \
    "$import_script" --archive "$archive" --manifest "$manifest" \
    --checksum "$archive_sha256" --containerd-root "$workdir/containerd"
assert_contains "$failed_log" "ctr images import failed"
assert_not_contains "$failed_log" "import_result=IMPORTED_VERIFIED"
[[ "$(import_call_count "$failed_calls")" == "1" ]] || {
    echo "ctr import failure was not attempted exactly once" >&2
    exit 1
}
pass "ctr import failure never reports a successful release"

oci_release="$workdir/release-oci"
oci_build_log="$logs/build-oci.log"
run_expect 0 "$oci_build_log" "build OCI archive" \
    env FAKE_DOCKER_SAVE_FORMAT=oci \
    "$fixture/applications/shop/scripts/build-shop.sh" \
    --commit "$fixture_commit" --sequence 3 --platform linux/amd64 \
    --output-dir "$oci_release"
oci_manifest="$oci_release/shop-${fixture_commit:0:12}-r3-linux-amd64.manifest"
oci_archive_name="$(manifest_value archive_name "$oci_manifest")"
oci_archive="$oci_release/$oci_archive_name"
oci_archive_sha256="$(sha256sum -- "$oci_archive" | awk '{print $1}')"
tar -tf "$oci_archive" | grep -Fqx 'index.json' || {
    echo "OCI test archive does not contain index.json" >&2
    exit 1
}
oci_state="$workdir/ctr-oci"
oci_calls="$oci_state/calls.log"
oci_import_log="$logs/import-oci.log"
run_expect 0 "$oci_import_log" "import OCI archive" \
    env FAKE_CTR_STATE="$oci_state" FAKE_CTR_CALL_LOG="$oci_calls" \
    "$import_script" --archive "$oci_archive" --manifest "$oci_manifest" \
    --checksum "$oci_archive_sha256" --containerd-root "$workdir/containerd"
assert_contains "$oci_import_log" "import_result=IMPORTED_VERIFIED"
[[ "$(import_call_count "$oci_calls")" == "1" ]] || {
    echo "OCI import did not call ctr images import exactly once" >&2
    exit 1
}
pass "OCI layout build and import preserve both refs and digests"

printf 'Offline delivery tests passed: %s groups\n' "$passes"
