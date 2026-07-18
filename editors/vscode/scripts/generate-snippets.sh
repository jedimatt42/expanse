#!/bin/bash
# Generate FC API code snippets for the Expanse VS Code extension.
# Reads fc_api_signatures.txt and writes snippets/expanse.code-snippets.
# Usage: ./generate-snippets.sh

set -euf

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
PROJECT_ROOT="$(cd "$SCRIPT_DIR/../../.." && pwd)"
SIGNATURES_FILE="$PROJECT_ROOT/src/main/resources/fc_api_signatures.txt"
OUTPUT_FILE="$SCRIPT_DIR/../snippets/expanse.code-snippets"

emit_static_snippet() {
  # Emit a single static snippet entry. Caller passes key, prefix, description,
  # body, and (optional) scope as positional args. Snippet body may contain
  # literal ${N:...} tabstop placeholders prefixed with backslash in the source.
  local key="${1:-}"
  local prefix="${2:-}"
  local description="${3:-}"
  local body="${4:-}"
  local scope="${5:-}"

  printf ',\n'
  printf '  "%s": {\n' "$key"
  printf '    "prefix": "%s",\n' "$prefix"
  if [ -n "$scope" ]; then
    printf '    "scope": "%s",\n' "$scope"
  fi
  printf '    "body": "%s",\n' "$body"
  printf '    "description": "%s"\n' "$description"
  printf '  }'
}

emit_static_snippets() {
  emit_static_snippet \
    "expanse-main" \
    "main" \
    "int main(char* args) entry point" \
    "int main(char* args) {\n\t\${1:}\n\treturn 0;\n}"

  emit_static_snippet \
    "expanse-function" \
    "func" \
    "Function definition template" \
    "\${1:int} \${2:name}(\${3:}) {\n\t\${4:}\n}"

  emit_static_snippet \
    "expanse-if" \
    "if" \
    "if statement" \
    "if (\${1:condition}) {\n\t\${2:}\n}"

  emit_static_snippet \
    "expanse-ifelse" \
    "ifelse" \
    "if/else statement" \
    "if (\${1:condition}) {\n\t\${2:}\n} else {\n\t\${3:}\n}"

  emit_static_snippet \
    "expanse-for" \
    "for" \
    "for loop" \
    "for (\${1:int i = 0}; \${2:i < N}; \${3:i = i + 1}) {\n\t\${4:}\n}"

  emit_static_snippet \
    "expanse-while" \
    "while" \
    "while loop" \
    "while (\${1:condition}) {\n\t\${2:}\n}"

  emit_static_snippet \
    "expanse-switch" \
    "switch" \
    "switch statement" \
    "switch (\${1:expr}) {\n\tcase \${2:value}:\n\t\t\${3:}\n\t\tbreak;\n\tdefault:\n\t\t\${4:}\n}"

  # Function annotation snippets
  emit_static_snippet \
    "expanse-bank-attr" \
    "bank" \
    "@bank(N) attribute forcing a function into a specific SAMS bank" \
    "@bank(\${1:0}) \${2:void name}(\${3:}) {\n\t\${4:}\n}"

  emit_static_snippet \
    "expanse-asm-attr" \
    "asm" \
    "@asm function with raw TMS9900 assembly body.  Parameters arrive in R1..R7; param names alias their incoming register.  No prologue/epilogue is emitted — the body must include B *R11 to return." \
    "@asm \${1:int name}(\${2:int a, int b}) {\n\t\${3:A b, a}\\n\\t\${4:B *R11}\n}"

emit_static_snippet \
    "expanse-asm-bank-attr" \
    "asm-bank" \
    "Compose @asm and @bank(N) on the same function (either order is valid).  The asm body is emitted verbatim in the forced bank.  Arguments arrive in R1..R7; the compiler emits no prologue or epilogue — emit B *R11 to return." \
    "@bank(\${1:0}) @asm \${2:int name}(\${3:int x}) {\n\t\${4:}\\t\\tB *R11\n}"
}

{
  printf '{\n'
  first=1

  while IFS='' read -r line || [ -n "$line" ]; do
    # Skip comments and blank lines
    case "$line" in
      \#*) continue ;;
      '')  continue ;;
    esac

    # Parse: ordinal return_type_and_funcname(params...)
    # ordinal is the first space-separated word
    ordinal="${line%% *}"
    # Rest after ordinal
    after_ordinal="${line#* }"
    # Everything before the outermost ( is return_type + function_name
    before_paren="${after_ordinal%%(*}"
    # Function name is the last word before (
    funcname="${before_paren##* }"
    # Return type is everything before the function name
    return_type="${before_paren%$funcname}"
    return_type="$(echo "$return_type" | sed 's/[[:space:]]*$//')"
    # Parameters = everything between ( and )
    params="${after_ordinal#*\(}"
    params="${params%%)}"

    # Build snippet body with tab-stop placeholders
    if [ -z "$params" ]; then
      body="fc_${funcname}();"
    else
      body="fc_${funcname}("
      idx=1
      old_ifs="$IFS"
      IFS=','
      set -f
      for param in $params; do
        param="$(echo "$param" | sed 's/^[[:space:]]*//;s/[[:space:]]*$//')"
        [ "$idx" -gt 1 ] && body="$body, "
        body="$body\${${idx}:${param}}"
        idx=$((idx + 1))
      done
      set +f
      IFS="$old_ifs"
      body="$body);"
    fi

    # JSON output
    [ "$first" -eq 0 ] && printf ',\n'
    first=0

    printf '  "fc_%s": {\n' "$funcname"
    printf '    "prefix": "fc_%s",\n' "$funcname"
    printf '    "body": "%s",\n' "$body"
    printf '    "description": "%s fc_%s(%s)"\n' "$return_type" "$funcname" "$params"
    printf '  }'
  done

  # Static language-level snippets (control flow + function annotations).
  # These are appended after the FC API entries; regeneration preserves them.
  emit_static_snippets

  printf '\n}\n'
} < "$SIGNATURES_FILE" > "$OUTPUT_FILE"

echo "Generated: $OUTPUT_FILE"
