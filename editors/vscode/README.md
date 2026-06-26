# Expanse Language Support for Visual Studio Code

Syntax highlighting, language configuration, code snippets, and language-server integration for the [Expanse for ForceCommand](https://github.com/jedimatt42/expanse) programming language (`.xfc` files).

## Features

### Syntax Highlighting

Full TextMate grammar covering all Expanse v1 constructs:

| Token | Appearance |
|---|---|
| Keywords | `if`, `else`, `while`, `for`, `return`, `break`, `continue`, `switch`, `case`, `default` |
| Types | `int`, `char`, `bool`, `void`, `handle`, `funcptr` |
| Struct/union names | Highlighted after `struct` / `union` keyword (`struct DeviceServiceRoutine`) |
| FC API functions | Category-prefixed calls distinguished with `support.function` scope |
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

**FC API functions** — category prefix followed by the API name:

- `term_putc` → `term_putc(${1:int});`
- `dsr_open` → `dsr_open(${1:struct DeviceServiceRoutine*}, ${2:struct PAB*}, ${3:char*}, ${4:int}, ${5:int});`
- `dsr_catalog` → `dsr_catalog(${1:struct DeviceServiceRoutine*}, ${2:char*}, ${3:funcptr<void(struct VolInfo*)>}, ${4:funcptr<void(struct DirEntry*)>});`

All 99 FC API functions from `fc_api_signatures.txt` are included, covering terminal I/O, SAMS memory, DSR file operations, VDP, audio, speech, mouse, TIPI networking, TLS, string utilities, and more.

### Language Configuration

- **Comment toggling**: `//` line comments, `/* */` block comments
- **Bracket matching**: `()`, `{}`, `[]`
- **Auto-closing pairs**: `{`, `(`, `[`, `"`, `'`
- **Indentation**: Automatic indent after `{`, dedent after `}`
- **Folding**: Collapse `/* */` block comments and `{ }` blocks

### Language Server

When the extension activates for an `.xfc` file, it starts the Expanse compiler in language-server mode:

```sh
expanse --lsp
```

The language server provides:

- compiler diagnostics while editing
- completions for keywords, builtin types, compiler built-ins, Force Command API functions, and predefined constants
- hover text for Force Command API and builtin function signatures

Configure the compiler path in VS Code settings if `expanse` is not on your `PATH`:

```json
{
  "expanse.server.path": "/path/to/expanse"
}
```

Optional protocol tracing is available with `expanse.server.trace`: `off`, `messages`, or `verbose`.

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
- The `expanse` compiler executable available on `PATH`, or configured with `expanse.server.path`

## Development

Install dependencies and compile the extension client:

```sh
cd editors/vscode
npm install
npm run compile
```

## License

MIT — see the [repository root license](../../LICENSE) for details.
