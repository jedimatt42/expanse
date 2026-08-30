# Text User Interface API (`tui_`)

The TUI API is a small windowed widget toolkit that draws into the standard
Force Command text screen. It provides overlapping bordered windows,
interactive widgets (buttons, lists, text fields, checkboxes, progress bars,
labels), modal dialogs, pop-up menus, and a keyboard event queue.

Everything is drawn with the console's character grid; coordinates throughout
are **screen character cells, 0-based**. Widget positions are relative to their
parent window's client area (the interior inside the border).

## Model Overview

**Memory pool.** The TUI is a bump allocator over one caller-provided buffer.
Call `tui_init(pool, size)` before anything else; the pool must be large enough
for the state block plus every window (~64 bytes), widget (20-96 bytes by
type), and list item (~44 bytes) you will create. There is no garbage
collection: destroying widgets and closing windows unlinks them but never
reclaims bytes; `tui_done()` resets the whole system. The demo default of 4096
bytes is a starting point. In Expanse, pool and object references use the
`handle` type.

**Windows.** `tui_win_open` pushes a new window on top of the window stack.
Each window owns a title (up to 40 chars), colors, and border flags. Closing a
window repaints the windows beneath (only up to 10 stacked windows repaint
correctly).

**Widgets.** Widgets attach to a window at creation time. A focused widget
receives key events first. Tab (key code 6) cycles focus across
visible+enabled widgets; note the traversal order is the **reverse** of
creation order.

**Events.** The program pumps `tui_get_event` in its own loop. It is
non-blocking; a held key does not auto-repeat (only fresh presses are
reported). Widget activation (Enter or Space on a focused button, checkbox, or
list item) is converted into a `TUI_EV_WIDGET_ACTIVATED` event inside
`tui_get_event`.

**Colors.** Foreground/background arguments are TI 4-bit colors 0..15 (see the
`COLOR_*` constants in the [Graphics API](gfx.md#predefined-constants)).
Unlike the graphics API, TUI color setters do **not** accept -1 for
"unchanged" -- always pass a valid color.

**Key codes.** Keys come from the console keyboard scan in BASIC mode:
printable ASCII 32..126, plus `13` Enter, `32` Space, `6` Tab (focus next),
`2` BREAK/FCTN-4 (context: cancel/close), `8/9/10/11` left/right/down/up,
`3` delete, `4` insert, `7` erase, `15` back/escape, `132` END, `147` BEGIN
(HOME) -- see the `KSCAN_CODE` constants.

## Predefined Constants

| Group | Constants | Values |
| ----- | --------- | ------ |
| Event types (`TUI_EVENT_TYPE`) | `TUI_EV_NONE` | 0 |
| | `TUI_EV_KEY` | 1 |
| | `TUI_EV_MOUSE_CLICK` | 2 (defined; not currently produced) |
| | `TUI_EV_MOUSE_MOVE` | 3 (defined; not currently produced) |
| | `TUI_EV_WIDGET_ACTIVATED` | 4 |
| Widget types (`TUI_WIDGET_TYPE`) | `TUI_WIDGET_BUTTON` | 0 |
| | `TUI_WIDGET_LABEL` | 1 |
| | `TUI_WIDGET_LIST` | 2 |
| | `TUI_WIDGET_TEXTFIELD` | 3 |
| | `TUI_WIDGET_CHECKBOX` | 4 |
| | `TUI_WIDGET_PROGRESSBAR` | 5 |
| Border flags (`TUI_BORDER_FLAGS`) | `TUI_BF_TOP` | 0x01 |
| | `TUI_BF_BOTTOM` | 0x02 |
| | `TUI_BF_SIDES` | 0x04 |
| | `TUI_BF_ALL` | 0x07 |

The `struct tui_event` record (type, widget, key, mouse x/y/buttons) is not
pre-declared by the compiler; TUI calls in Expanse take it as an opaque
`handle`, and widget/window identity is likewise a `handle` returned from the
create functions.

## Function Reference

### `tui_box`

```c
void tui_box(int x, int y, int w, int h)
```

Draws a bordered rectangle in full-screen coordinates and **blanks its
interior** with spaces.

**Parameters:** `x`, `y` top-left cell; `w`, `h` size in cells. Does nothing
when `w < 2` or `h < 2`.

**Returns:** nothing.

**Details:** uses OEM box glyphs (corners `>DA`/`>BF`/`>C0`/`>D9`, edges
`>C4`/`>B3`) and the current color pair set by `tui_set_color`; in per-cell
attribute modes the border cells are colored. No clipping -- keep rectangles on
screen.

---

### `tui_box_title`

```c
void tui_box_title(int x, int y, int w, int h, char* title)
```

Draws a `tui_box` and centers `title` on its top border.

**Parameters:** as `tui_box`, plus `title` -- null-terminated string, at most
`w - 2` characters are shown.

**Returns:** nothing.

**Details:** a shorter replacement title does **not** erase the remnants of a
longer one previously drawn on that border -- redraw the box first.

---

### `tui_button_create`

```c
handle tui_button_create(handle parent, int x, int y, int w, char* label)
```

Creates a push-button widget in window `parent`.

**Parameters:**

| Parameter | Type | Description |
| --------- | ---- | ----------- |
| `parent` | `handle` | Owning window (from `tui_win_open` or `tui_menu_create`). |
| `x`, `y` | `int` | Position relative to the window's client area. |
| `w` | `int` | Total width including the two bracket cells; usable label width is `w - 2`. |
| `label` | `char*` | Button text, stored up to 40 characters. **Not drawn at all** if longer than `w - 2` -- pad it (e.g. `"  OK  "`) to taste. |

**Returns:** a widget handle, or `0` if the pool is exhausted.

**Details:** height is 1 row. The brackets indicate state: `[ ]` normal,
`< >` focused, `( )` disabled (and dimmed). Activates on Enter (13) or Space
(32), producing `TUI_EV_WIDGET_ACTIVATED`.

---

### `tui_button_set_label`

```c
void tui_button_set_label(handle button, char* label)
```

Changes a button's label (truncated to 40 chars) and re-renders it.

**Parameters:** `button` must be a handle returned by `tui_button_create`;
`label` null-terminated text.

**Returns:** nothing.

---

### `tui_checkbox_create`

```c
handle tui_checkbox_create(handle parent, int x, int y, char* label)
```

Creates a toggleable checkbox.

**Parameters:** `parent` window handle; `x`, `y` client-relative; `label` text
up to 40 chars. Width is automatic: `4 + strlen(label)`.

**Returns:** widget handle or `0` on pool exhaustion.

**Details:** renders `[ ]` / `[*]` (or `<*>` focused, `( )` disabled) followed
by a space and the label. Enter/Space toggles the state and activates the
widget.

---

### `tui_checkbox_get`

```c
int tui_checkbox_get(handle checkbox)
```

**Parameters:** `checkbox` widget handle.

**Returns:** 1 if checked, 0 if unchecked (also 0 for a null/wrong-type
handle).

---

### `tui_checkbox_set`

```c
void tui_checkbox_set(handle checkbox, int state)
```

Sets the checked state and re-renders.

**Parameters:** `state` is normalized -- 0 unchecked, any other value checked.

**Returns:** nothing.

---

### `tui_confirm_box`

```c
int tui_confirm_box(char* title, char* msg)
```

Displays a modal Yes/No confirmation dialog and blocks until answered.

**Parameters:**

| Parameter | Type | Description |
| --------- | ---- | ----------- |
| `title` | `char*` | Window title (may be NULL -> no title). |
| `msg` | `char*` | Message text, single line (truncated visually to 80 chars, no wrapping). |

**Returns:** `1` if **Yes** was activated; `0` if No, if the dialog was
cancelled with FCTN-4/BREAK (code 2), or if window creation failed.

**Details:** the dialog is 7 rows tall, centered on screen, with two buttons
(Yes focused first) and Tab cycling between them. Message box consumes all keys
while open.

---

### `tui_dispatch_event`

```c
int tui_dispatch_event(handle event)
```

Classifies an event record obtained from `tui_get_event`.

**Parameters:** `event` handle to a `tui_event` record filled by
`tui_get_event`.

**Returns:** `1` if the event pointer is valid and its `type` is not
`TUI_EV_NONE`; otherwise `0`.

**Details:** all widget routing already happened inside `tui_get_event`, so
this call is a convenience predicate, not a router.

---

### `tui_done`

```c
void tui_done()
```

Shuts the TUI down.

**Parameters / returns:** none.

**Details:** simply discards the context. After calling it, every window and
widget handle is invalid and only `tui_init` may be called next. It does not
erase anything from the screen.

---

### `tui_fill`

```c
void tui_fill(int x, int y, int w, int h, int ch)
```

Fills a screen rectangle with a character.

**Parameters:** `x`, `y`, `w`, `h` full-screen cell coordinates; `ch` the byte
value to write into every cell (e.g. `' '` for blank).

**Returns:** nothing.

**Details:** each cell gets `ch` plus the current color attribute (in
attribute modes). No clipping.

---

### `tui_get_event`

```c
int tui_get_event(handle event)
```

Polls the keyboard once and fills the event record.

**Parameters:** `event` -- handle to an event record to fill.

**Returns:** `1` if an event was produced, `0` if no fresh keypress (the event
is still zeroed, with `type = TUI_EV_NONE`).

**Details:**

- Non-blocking, single keyboard scan. Held keys are suppressed until released
  (no auto-repeat).
- Key code 6 (Tab) advances focus and still reports the event as a
  `TUI_EV_KEY` with `key = 6`.
- Key code 2 (FCTN-4) closes the bottom-most window with no children, but only
  when that window is not interactive; otherwise it is delivered as a key for
  the app (dialogs interpret it as cancel).
- If the focused widget handles the key (`tui_handle_widget_key` -- e.g. a list
  scrolling, a button activating), the event type becomes
  `TUI_EV_WIDGET_ACTIVATED` with `widget` set, for activation keys; movement
  keys are consumed silently and reported as `TUI_EV_KEY`.
- The mouse fields of the event are always 0; mouse events are not produced.

---

### `tui_get_focus`

```c
handle tui_get_focus()
```

**Returns:** the handle of the currently focused widget, or `0` if none.

---

### `tui_gotoxy`

```c
void tui_gotoxy(int x, int y)
```

Moves the shared text cursor to full-screen cell (`x`, `y`) (0-based) for
subsequent `tui_putc`/`tui_puts`.

**Parameters:** `x`, `y` screen cells. **Returns:** nothing.

---

### `tui_has_color`

```c
int tui_has_color()
```

**Returns:** 1 if the current screen mode has a per-cell color attribute table
(F18A 80-column color text), 0 if colors are global (VDP register 7).

**Details:** when 0, the attribute writes of `tui_box`/`tui_fill`/`tui_puts`
degrade gracefully to character-only updates; the global register-7 pair still
applies.

---

### `tui_hline`

```c
void tui_hline(int x, int y, int w)
```

Draws a horizontal line of `w` cells using the OEM horizontal glyph (`>C4`) in
the current color.

**Parameters:** `x`, `y` start cell; `w` length. **Returns:** nothing.

---

### `tui_init`

```c
int tui_init(handle pool, int size)
```

Initializes the TUI over a caller-provided memory pool. Must be called before
any other `tui_` function.

**Parameters:**

| Parameter | Type | Description |
| --------- | ---- | ----------- |
| `pool` | `handle` | Reference to the memory block the TUI allocates from (e.g. a `sams_calloc`-ed buffer; see [SAMS API](sams.md)). |
| `size` | `int` | Pool size in bytes. 4096 is a practical minimum for demos; budget ~64 bytes per window, 20-96 per widget, 44 per list item. |

**Returns:** `0` on success, `-1` if the pool is too small to hold the TUI
state.

**Details:** allocation is bump-only; running out returns `0`/`-1` from create
calls. Call `tui_done` (or re-`tui_init` with a fresh pool) to release
everything.

---

### `tui_input_box`

```c
int tui_input_box(char* title, char* prompt, char* buf, int len)
```

Displays a modal single-line text entry dialog and blocks for input.

**Parameters:**

| Parameter | Type | Description |
| --------- | ---- | ----------- |
| `title` | `char*` | Window title (NULL allowed). |
| `prompt` | `char*` | Label shown above the field. |
| `buf` | `char*` | In/out buffer: pre-loaded into the field (as current text), and on accept receives the edited text. |
| `len` | `int` | Size of `buf`; at most `len - 1` characters plus NUL are copied out. |

**Returns:** `1` if accepted (OK activated or Enter pressed), `0` if cancelled
(FCTN-4/BREAK) or on allocation failure (leaving `buf` untouched).

**Details:** the field edits up to 80 characters regardless of `len`; the
dialog tries to widen itself to fit. Editing supports backspace (15), delete
(3), clear (7), arrows (8/9), HOME (147), END (132), and printable insertion
at the cursor.

---

### `tui_label_create`

```c
handle tui_label_create(handle parent, int x, int y, char* text)
```

Creates a static text label.

**Parameters:** `parent` window handle; `x`, `y` client-relative; `text` up to
80 characters (NULL gives an empty label).

**Returns:** widget handle or `0`.

**Details:** height 1, width = string length. Labels are visible but **not**
focusable or interactive (skipped by Tab). Replacing text with a shorter
string leaves the tail of the old text on screen -- clear the row first (e.g.
with `tui_fill` or `tui_win_puts` of spaces).

---

### `tui_label_set_text`

```c
void tui_label_set_text(handle label, char* text)
```

Updates a label's text (cap 80) and recomputes its width; re-renders.
**Returns:** nothing.

---

### `tui_list_add`

```c
int tui_list_add(handle list, char* item)
```

Appends an item to the end of a list widget.

**Parameters:** `list` widget handle; `item` text -- stored truncated to 39
characters.

**Returns:** the new item's 0-based index, or `-1` on pool exhaustion or wrong
widget type. Re-renders the list (a scrollbar appears when `count > h`).

---

### `tui_list_clear`

```c
void tui_list_clear(handle list)
```

Removes all items, resets the selection and scroll offset.
**Returns:** nothing. Item memory is **not** reclaimed.

---

### `tui_list_count`

```c
int tui_list_count(handle list)
```

**Returns:** the number of items (0 if the handle is not a list).

---

### `tui_list_create`

```c
handle tui_list_create(handle parent, int x, int y, int w, int h)
```

Creates a scrollable selection list.

**Parameters:** `parent` window handle; `x`, `y` client-relative; `w` width in
cells (the 1-cell scrollbar column is taken from this width when items
overflow); `h` visible rows.

**Returns:** widget handle or `0`.

**Details:** initially empty with selection -1. Keys while focused: Up (11) /
Down (10) move the selection, HOME (147) / END (132) jump to ends, Enter /
Space **activate** (`TUI_EV_WIDGET_ACTIVATED`, only when an item is selected).
The selected row shows a `>10` marker cell when the list is focused; the scroll
bar uses a `>DB` thumb on a `>B0` track.

---

### `tui_list_get_selected`

```c
int tui_list_get_selected(handle list)
```

**Returns:** the selected index, or `-1` when nothing is selected (or wrong
type).

---

### `tui_list_insert`

```c
int tui_list_insert(handle list, int index, char* item)
```

Inserts `item` so it becomes index `index`.

**Parameters:** `index` in `0 .. count` (count = append). The current selection
at or after `index` shifts down automatically.

**Returns:** `index` on success, `-1` on invalid index, wrong type, or pool
exhaustion.

---

### `tui_list_remove`

```c
void tui_list_remove(handle list, int index)
```

Removes the item at `index` (no-op if out of range). Selection is cleared to
-1 when the selected item is removed; the scroll window adjusts.
**Returns:** nothing. Memory is not reclaimed.

---

### `tui_list_set_selected`

```c
void tui_list_set_selected(handle list, int index)
```

Selects an item programmatically and scrolls it into view; re-renders.

**Parameters:** `index` in `-1 .. count-1`; **-1 clears the selection**.
Out-of-range values are ignored. **Returns:** nothing.

---

### `tui_menu_create`

```c
handle tui_menu_create(int x, int y, handle items, int count)
```

Opens a popup menu: a borderless-looking small window containing a single list
of `items`.

**Parameters:**

| Parameter | Type | Description |
| --------- | ---- | ----------- |
| `x`, `y` | `int` | Screen cell for the menu's top-left corner. |
| `items` | `handle` | Reference to an array of `count` null-terminated item strings. |
| `count` | `int` | Number of items; must be > 0. |

**Returns:** a window handle (the menu **is** a window), or `0` on bad
parameters or pool exhaustion.

**Details:** width = longest item + 4, height = count + 2 (clamped to screen).
Item 0 is pre-selected and the embedded list has focus. The menu is **not**
modal: your event loop drives it. Arrow keys move the selection; Enter/Space
produce `TUI_EV_WIDGET_ACTIVATED` with `widget` = the menu's list. Code 2
(BREAK) is delivered as a plain key for you to treat as cancel. You must call
`tui_menu_destroy` when done.

---

### `tui_menu_destroy`

```c
void tui_menu_destroy(handle menu)
```

Closes a menu window (equivalent to `tui_win_close`), repainting what was
underneath. Null-safe. **Returns:** nothing.

---

### `tui_menu_get_selected`

```c
int tui_menu_get_selected(handle menu)
```

**Returns:** the current selection index of the menu's list (0-based), or `-1`
if the menu has no selection or no list. Call it after an activation event (or
while the menu is open).

---

### `tui_message_box`

```c
int tui_message_box(char* title, char* msg)
```

Displays a modal message dialog with a single OK button; blocks until
dismissed.

**Parameters:** `title` (NULL -> "Message"); `msg` -- one line, visually
truncated to 80 characters (no wrapping).

**Returns:** `0` always (including allocation failure). It does not report a
dismiss reason -- use `tui_confirm_box` when you need the user's choice.

---

### `tui_progressbar_create`

```c
handle tui_progressbar_create(handle parent, int x, int y, int w)
```

Creates a progress indicator: `[#####----]` with `>DB` fill cells.

**Parameters:** `parent`, `x`, `y` as other widgets; `w` total width including
brackets (minimum usable fill is 1).

**Returns:** widget handle or `0`. Height 1. Progress bars are display-only
(not focusable).

---

### `tui_progressbar_set`

```c
void tui_progressbar_set(handle progressbar, int value)
```

Sets the fill percentage and re-renders.

**Parameters:** `value` is clamped to 0..100. **Returns:** nothing.

---

### `tui_putc`

```c
void tui_putc(int c)
```

Writes one character at the shared text cursor (set by `tui_gotoxy` or window
positioning calls).

**Parameters:** `c` byte value in the TI character set. Control characters are
**not** interpreted (unlike `term_putc`); the value goes straight to the screen
cell.

**Returns:** nothing. The cursor advances and wraps at the right edge, clamped
to the bottom row (no scrolling).

---

### `tui_puts`

```c
void tui_puts(char* s)
```

Writes a null-terminated string at the cursor, raw, with the same
advance/wrap/no-control-code behavior as `tui_putc`.

---

### `tui_screen_height`

```c
int tui_screen_height()
```

**Returns:** the current screen height in cells (a runtime value: 24, 26, or 30
depending on the active display mode).

---

### `tui_screen_width`

```c
int tui_screen_width()
```

**Returns:** the current screen width in cells (typically 40 or 80; 32 in
graphics tile modes).

---

### `tui_set_color`

```c
void tui_set_color(int foreground, int background)
```

Sets the global drawing color pair used by subsequent `tui_*` output.

**Parameters:** `foreground`, `background` TI colors 0..15. The background is
masked to 4 bits; the foreground is not masked, so pass clean values.
**Returns:** nothing.

---

### `tui_set_focus`

```c
void tui_set_focus(handle widget)
```

Moves keyboard focus to `widget` (alias of `tui_widget_focus`).

**Parameters:** a widget handle (visible or not; focus silently moves when the
widget is enabled). **Returns:** nothing.

---

### `tui_textfield_create`

```c
handle tui_textfield_create(handle parent, int x, int y, int w)
```

Creates a single-line editable text field.

**Parameters:** `parent`, `x`, `y` as other widgets; `w` **visible width**
only. Storage is fixed at 80 characters regardless of `w`; when the cursor
passes the visible window the content scrolls horizontally.

**Returns:** widget handle or `0`.

**Details:** editing keys: backspace (15), delete (3), clear-all (7), left (8),
right (9), HOME (147), END (132), printables 32..126 insert at cursor. Enter
is deliberately **not** consumed, so dialogs see it as a plain key. The field
never "activates".

---

### `tui_textfield_get`

```c
char* tui_textfield_get(handle field)
```

**Returns:** a pointer to the field's internal NUL-terminated buffer (empty
string for a wrong handle). The pointer stays valid while the widget exists --
copy the text out before `tui_done()` if you need it later.

---

### `tui_textfield_set`

```c
void tui_textfield_set(handle field, char* text)
```

Replaces the field contents (truncated to 80 chars) and moves the cursor to
the end; re-renders. **Returns:** nothing.

---

### `tui_textfield_set_cursor`

```c
void tui_textfield_set_cursor(handle field, int position)
```

Places the edit cursor. **Parameters:** `position` clamped to `0 .. length`.
**Returns:** nothing.

---

### `tui_vline`

```c
void tui_vline(int x, int y, int h)
```

Draws a vertical line of `h` cells with the OEM vertical glyph (`>B3`).

**Parameters:** `x`, `y` start cell; `h` height. **Returns:** nothing.

---

### `tui_widget_destroy`

```c
void tui_widget_destroy(handle widget)
```

Removes a widget from its window's child list and clears focus if it was
focused. **Returns:** nothing.

**Details:** pool memory is **not** reclaimed and the widget's pixels are not
erased -- redraw/fill the area if it matters.

---

### `tui_widget_disable`

```c
void tui_widget_disable(handle widget)
```

Clears the enabled flag: the widget stops receiving keys, is skipped by Tab,
renders dimmed (buttons/checkboxes), and loses focus if it had it.
**Returns:** nothing.

---

### `tui_widget_enable`

```c
void tui_widget_enable(handle widget)
```

Re-enables a disabled widget and re-renders. **Returns:** nothing.

---

### `tui_widget_focus`

```c
void tui_widget_focus(handle widget)
```

Focuses the widget (no-op if it is disabled). Updates the focused widget's
rendering (buttons/checkboxes switch to angle brackets). **Returns:** nothing.

---

### `tui_widget_hide`

```c
void tui_widget_hide(handle widget)
```

Hides a widget and **blanks its screen cells**. Focus is not transferred; the
hidden widget is skipped by Tab and key handling until shown again.
**Returns:** nothing.

---

### `tui_widget_show`

```c
void tui_widget_show(handle widget)
```

Shows a hidden widget and re-renders it. **Returns:** nothing.

---

### `tui_win_close`

```c
void tui_win_close(handle window)
```

Closes a window, removes it from the stack, blanks its rectangle, and repaints
all remaining windows bottom-to-top. If the closed window held the focus, focus
is restored to the topmost remaining window's last-focused enabled child.
Null-safe. **Returns:** nothing.

**Details:** the repaint walks at most 10 stacked windows; deeper overlaps may
leave stale pixels.

---

### `tui_win_gotoxy`

```c
void tui_win_gotoxy(handle window, int x, int y)
```

Positions the shared text cursor at (`window's client origin` + `x`, `y`) --
i.e. client-relative coordinates for the following `tui_win_putc`/`puts`.
**Returns:** nothing.

---

### `tui_win_move`

```c
void tui_win_move(handle window, int x, int y)
```

Moves a window to a new top-left screen cell, blanking the old area and
redrawing the border and children. **Returns:** nothing.

---

### `tui_win_open`

```c
handle tui_win_open(int x, int y, int w, int h)
```

Opens a new bordered window on top of the stack.

**Parameters:**

| Parameter | Type | Description |
| --------- | ---- | ----------- |
| `x`, `y` | `int` | Top-left cell of the window frame, screen coordinates (0-based). |
| `w`, `h` | `int` | Full size including borders, in cells. |

**Returns:** window handle, or `0` on pool exhaustion.

**Details:** the window starts with all borders (`TUI_BF_ALL`), white-on-black
text, an empty title, a client area inset by one cell on each side, and the
screen area blanked. Coordinates within the window for widgets and window text
start at the client area `(x+1, y+1)`.

---

### `tui_win_printf`

```c
void tui_win_printf(handle window, char* format)
```

Formatted output into a window at the current cursor. Expanse does not support
variadic calls; compose values with the [string API](str.md) and print plain
strings, or use the substitution subset the FC runtime supports.

**Parameters:** `window` target; `format` string. The underlying FC
implementation recognizes `%s`, `%d`, `%u`, and `%%` (no widths, flags, or
other specifiers; `%s` with a null argument prints `(null)`).

**Returns:** nothing.

**Details:** output uses the cursor-advancing window print path (control
characters **are** interpreted, and printing past the last line scrolls the
whole screen, not just the window) -- see `tui_win_puts`.

---

### `tui_win_putc`

```c
void tui_win_putc(handle window, int c)
```

Writes one character at the window-scoped cursor position.

**Details:** `window` is used only for the cursor bookkeeping; the actual write
goes through the console character path, so `\b \f \n \r \t \v` behave as in
`term_putc`, including the possibility of scrolling the entire screen. Prefer
`tui_putc`/`tui_fill` for confined drawing.

---

### `tui_win_puts`

```c
void tui_win_puts(handle window, char* s)
```

Writes a string at the window-scoped cursor, with the control-code and
scrolling semantics of `tui_win_putc`. **Returns:** nothing.

---

### `tui_win_resize`

```c
void tui_win_resize(handle window, int w, int h)
```

Changes a window's total size (borders included), blanking the old rectangle,
redrawing the frame, and re-rendering all children. **Returns:** nothing.

---

### `tui_win_scroll`

```c
void tui_win_scroll(handle window, int lines)
```

Scrolls only the window's client area.

**Parameters:** `lines` > 0 moves content **up** (blank rows appear at the
bottom); < 0 moves content **down** (blank at the top); 0 does nothing.

**Returns:** nothing.

**Details:** keep `|lines|` smaller than the client height -- there is no
clamping. In attribute modes the color table scrolls with the text.

---

### `tui_win_set_border`

```c
void tui_win_set_border(handle window, int flags)
```

Sets which edges draw a border and recomputes the client area from the flags.

**Parameters:** `flags` a combination of `TUI_BF_TOP`, `TUI_BF_BOTTOM`,
`TUI_BF_SIDES` (`TUI_BF_ALL` for a full box). **Returns:** nothing.

---

### `tui_win_set_colors`

```c
void tui_win_set_colors(handle window, int foreground, int background)
```

Sets the window's color pair. **Returns:** nothing.

**Details:** stores the colors and repaints the border; content already drawn
is not recolored until it is redrawn.

---

### `tui_win_set_title`

```c
void tui_win_set_title(handle window, char* title)
```

Sets the window title (truncated to 40 characters) and redraws the top border
centered. **Returns:** nothing.

## Gotchas

- No memory is reclaimed until `tui_done`/`tui_init` -- long-running programs
  that add/remove many list items need a generous pool.
- Tab traverses children in reverse creation order.
- `tui_win_putc/puts/printf` share the console cursor and can scroll the whole
  screen; window drawing does not clip to the window.
- `tui_message_box` and cancel paths return `0`; there is no -1 "quit" signal.
- Mouse event types exist in the enum but nothing produces them.

## See Also

- [Terminal API](terminal.md) for raw text I/O.
- [Mouse API](mouse.md) for hardware pointer data.
- [SAMS API](sams.md) for allocating the TUI memory pool.
