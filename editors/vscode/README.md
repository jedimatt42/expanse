# Expanse Language Support for Visual Studio Code

Syntax highlighting, language configuration, and code snippets for the [Expanse for ForceCommand](https://github.com/jedimatt42/expanse) programming language (`.xfc` files).

## Features

### Syntax Highlighting

Full TextMate grammar covering all Expanse v1 constructs:

| Token | Appearance |
|---|---|
| Keywords | `if`, `else`, `while`, `for`, `return`, `break`, `continue`, `switch`, `case`, `default` |
| Types | `int`, `char`, `bool`, `void`, `handle`, `funcptr` |
| Struct/union names | Highlighted after `struct` / `union` keyword (`struct DeviceServiceRoutine`) |
| FC API functions | `fc_*` calls distinguished with `support.function` scope |
| Integer literals | Decimal (`123`) and hex (`0xABCD`) |
| String literals | `"..."` with escape sequences (`\n`, `\r`, `\t`, `\\`, `\'`, `\"`, `\0`) |
| Character literals | `'...'` with same escape support |
| Comments | Line (`//`) and block (`/* */`) |
| Operators | All arithmetic, comparison, logical, assignment, pointer, and member operators |

### Code Snippets (105 total)

**Control flow** — expand on keyword:

| Prefix | Expansion |
|---|---|
| `for` | `for (...) { ... }` |
| `while` | `while (...) { ... }` |
| `if` | `if (...) { ... }` |
| `ifelse` | `if (...) { ... } else { ... }` |
| `func` | function definition template |
| `main` | `int main(char* args) { ... }` |

**FC API functions** — prefix `fc_` followed by the API name:

- `fc_term_putc` → `fc_term_putc(${1:int});`
- `fc_dsr_open` → `fc_dsr_open(${1:struct DeviceServiceRoutine*}, ${2:struct PAB*}, ${3:char*}, ${4:int}, ${5:int});`
- `fc_dsr_catalog` → `fc_dsr_catalog(${1:struct DeviceServiceRoutine*}, ${2:char*}, ${3:funcptr<void(struct VolInfo*)>}, ${4:funcptr<void(struct DirEntry*)>});`

All 99 FC API functions from `fc_api_signatures.txt` are included, covering terminal I/O, SAMS memory, DSR file operations, VDP, audio, speech, mouse, TIPI networking, TLS, string utilities, and more.

### Language Configuration

- **Comment toggling**: `//` line comments, `/* */` block comments
- **Bracket matching**: `()`, `{}`, `[]`
- **Auto-closing pairs**: `{`, `(`, `[`, `"`, `'`
- **Indentation**: Automatic indent after `{`, dedent after `}`
- **Folding**: Collapse `/* */` block comments and `{ }` blocks

## Installation

**Option 1 — copy the directory:**

```sh
cp -r editors/vscode ~/.vscode/extensions/jedimatt42.expanse-language-0.1.0
```

**Option 2 — package as VSIX and install:**

```sh
npm install -g @vscode/vsce
cd editors/vscode
vsce package
code --install-extension expanse-language-0.1.0.vsix
```



## Regenerating FC API Snippets

Run the generation script if the API signatures change:

```sh
./editors/vscode/scripts/generate-snippets.sh
```

## Requirements

- VS Code 1.75 or later

## License

MIT — see the [repository root license](../../LICENSE) for details.
