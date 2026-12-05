# ks-utility's own settings for scripts/prepush.sh: what ci.yml runs, for what a round touched.
KOTLIN_PATHS='^kotlin/(utility|utility-[a-z]+)/|^kotlin/(settings|build)|^kotlin/gradle/|^lang/'
KOTLIN_CMDS=(
  "kotlin/playback-engine/gradlew -p kotlin -q --console=plain build checkKotlinAbi"
)
TAURI_PATHS='^rust/'
TAURI_CMDS=(
  "cargo test --manifest-path rust/Cargo.toml"
  "cargo test --manifest-path rust/Cargo.toml --features signed-update"
  "cargo clippy --manifest-path rust/Cargo.toml --features signed-update --all-targets -- -D warnings"
)
TS_PATHS='^(typescript/|lang/|package\.json$|\.github/|specs/hindi-style\.md$)'
TS_CMDS=("npm test" "npm run check:lang")
