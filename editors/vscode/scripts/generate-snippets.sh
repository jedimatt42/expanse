#!/bin/bash
# Generate FC API code snippets for the Expanse VS Code extension.
# Reads fc_api_signatures.txt and writes snippets/expanse.code-snippets.
# Usage: ./generate-snippets.sh

set -euf

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
PROJECT_ROOT="$(cd "$SCRIPT_DIR/../../.." && pwd)"
SIGNATURES_FILE="$PROJECT_ROOT/src/main/resources/fc_api_signatures.txt"
OUTPUT_FILE="$SCRIPT_DIR/../snippets/expanse.code-snippets"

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

  printf '\n}\n'
} < "$SIGNATURES_FILE" > "$OUTPUT_FILE"

echo "Generated: $OUTPUT_FILE"
