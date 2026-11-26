#!/usr/bin/env bash
set -euo pipefail

project_dir="$(cd "$(dirname "$0")/.." && pwd)"
toolkit_dir="$project_dir/third_party/fit3-toolkit"
output_dir="$project_dir/native/build"
python_bin="python3"
if [[ -x "$project_dir/.venv-native/bin/python" ]]; then
  python_bin="$project_dir/.venv-native/bin/python"
fi

for tool in arm-none-eabi-gcc arm-none-eabi-ld arm-none-eabi-objcopy arm-none-eabi-nm arm-none-eabi-size; do
  if ! command -v "$tool" >/dev/null 2>&1; then
    echo "Missing $tool. Install the ARM GNU embedded toolchain first." >&2
    exit 1
  fi
done

mkdir -p "$output_dir"
"$python_bin" -I "$toolkit_dir/src/f3x/build_f3x.py" \
  "$project_dir/native/fitnav.c" \
  "$output_dir/fitnav.f3x" \
  --name "Fit Nav" \
  --icon-kind fitnav
"$python_bin" -I "$toolkit_dir/src/f3x/build_f3x.py" --check "$output_dir/fitnav.f3x"

f3a_work_dir="$(mktemp -d)"
trap 'rm -rf "$f3a_work_dir"' EXIT
ARM_GNU_BIN="$(dirname "$(command -v arm-none-eabi-gcc)")" \
  "$python_bin" -I "$project_dir/third_party/fit3-store-apps-games/apps/appcc.py" \
  "$project_dir/native/fitnav_f3a.c" --id fitnav --pt "Fit Nav" --en "Fit Nav" \
  -o "$f3a_work_dir/fitnav.f3a"
cp "$f3a_work_dir/fitnav.f3a" "$output_dir/fitnav.f3a"
