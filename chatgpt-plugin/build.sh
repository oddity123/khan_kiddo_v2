#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PKG_DIR="$SCRIPT_DIR/package"
DEFAULT_BASE_URL="https://khankiddo.top"
BASE_URL="$DEFAULT_BASE_URL"
OUTPUT_PATH="$SCRIPT_DIR/dist/khan-kiddo-chatgpt-plugin.zip"

usage() {
  cat <<'EOF'
用法: ./chatgpt-plugin/build.sh [选项]

选项:
  --base-url <url>   覆盖 MCP/OAuth 站点根地址（默认: https://khankiddo.top）
  --output <path>    指定输出 zip 路径（默认: chatgpt-plugin/dist/khan-kiddo-chatgpt-plugin.zip）
  -h, --help         显示帮助
EOF
}

while [[ $# -gt 0 ]]; do
  case "$1" in
    --base-url)
      BASE_URL="$2"
      shift 2
      ;;
    --output)
      OUTPUT_PATH="$2"
      shift 2
      ;;
    -h|--help)
      usage
      exit 0
      ;;
    *)
      echo "未知参数: $1" >&2
      usage >&2
      exit 1
      ;;
  esac
done

BASE_URL="${BASE_URL%/}"

STAGE_DIR="$(mktemp -d)"
trap 'rm -rf "$STAGE_DIR"' EXIT

cp -R "$PKG_DIR/." "$STAGE_DIR/"
find "$STAGE_DIR" -name ".DS_Store" -delete

python3 - "$STAGE_DIR" "$DEFAULT_BASE_URL" "$BASE_URL" <<'PY'
import json
import sys
from pathlib import Path

stage_dir = Path(sys.argv[1])
default_base = sys.argv[2].rstrip("/")
target_base = sys.argv[3].rstrip("/")

if target_base != default_base:
    for rel in ("plugin.json", "mcp.json"):
        p = stage_dir / rel
        text = p.read_text(encoding="utf-8")
        p.write_text(text.replace(default_base, target_base), encoding="utf-8")

plugin_data = json.loads((stage_dir / "plugin.json").read_text(encoding="utf-8"))
mcp_data = json.loads((stage_dir / "mcp.json").read_text(encoding="utf-8"))

allowed_plugin_keys = {
    "$schema", "name", "version", "description", "author",
    "homepage", "repository", "license", "keywords", "extensions"
}
extra_plugin_keys = set(plugin_data.keys()) - allowed_plugin_keys
if extra_plugin_keys:
    raise SystemExit(f"plugin.json contains unexpected top-level keys: {sorted(extra_plugin_keys)}")
for key in ("$schema", "name"):
    if not plugin_data.get(key):
        raise SystemExit(f"plugin.json missing required key: {key}")

allowed_mcp_keys = {"$schema", "mcpServers"}
extra_mcp_keys = set(mcp_data.keys()) - allowed_mcp_keys
if extra_mcp_keys:
    raise SystemExit(f"mcp.json contains unexpected top-level keys: {sorted(extra_mcp_keys)}")
if not mcp_data.get("mcpServers"):
    raise SystemExit("mcp.json missing mcpServers")

def check_paths(obj, label):
    if isinstance(obj, dict):
        for k, v in obj.items():
            check_paths(v, f"{label}.{k}")
    elif isinstance(obj, list):
        for i, v in enumerate(obj):
            check_paths(v, f"{label}[{i}]")
    elif isinstance(obj, str) and obj.startswith("./"):
        if ".." in Path(obj).parts:
            raise SystemExit(f"Unsafe relative path in {label}: {obj}")
        target = stage_dir / obj[2:]
        if not target.exists():
            raise SystemExit(f"Referenced file does not exist for {label}: {obj}")

check_paths(plugin_data, "plugin.json")
check_paths(mcp_data, "mcp.json")

skill_file = stage_dir / "skills" / "conversation-review" / "SKILL.md"
if not skill_file.exists():
    raise SystemExit("Missing skills/conversation-review/SKILL.md")

print(f"Validated plugin package (base_url={target_base})")
PY

mkdir -p "$(dirname "$OUTPUT_PATH")"
OUTPUT_ABS="$(cd "$(dirname "$OUTPUT_PATH")" && pwd)/$(basename "$OUTPUT_PATH")"
rm -f "$OUTPUT_ABS"

(
  cd "$STAGE_DIR"
  zip -r -X "$OUTPUT_ABS" . -x "*.DS_Store" -x "__MACOSX/*"
)

echo "Built: $OUTPUT_ABS"
