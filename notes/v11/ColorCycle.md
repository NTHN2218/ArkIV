# 🎨 Color Cycle

> Change a color tag's color without retyping it. Select, press a key, done.

**Where:** New Entry / Edit / Create Sub-Entry dialogs only
**Class:** `AutoHotkey.ColorCycle`

---

## Keys

| Key                | Action           |
|--------------------|------------------|
| `Ctrl+Alt+0`       | Next color →     |
| `Ctrl+Alt+Shift+0` | ← Previous color |

**Order (wraps around):**

```
v → i → b → g → y → o → r → v
violet  indigo  blue  green  yellow  orange  red
```

---

## How to use

1. Select the tagged text **including both pipes**
2. Press `Ctrl+Alt+0`
3. Press again to keep going

```
|v|hello|v|   →   |i|hello|i|   →   |b|hello|b|
```

The selection stays active, so you can keep pressing.

---

## What it does

| Selection                      | Result                                                   |
|--------------------------------|----------------------------------------------------------|
| One complete span              | Both tags change together                                |
| Several complete spans         | Each advances **independently** (`v`→`i`, `b`→`g`)       |
| Span containing another tag    | Only the **outer** span changes, inner text is untouched |
| Span plus plain text around it | Plain text is left alone                                 |

---

## When nothing happens

The key does **nothing** if the selection isn't fully valid:

| Selection                    | Why                       |
|------------------------------|---------------------------|
| `\|v\|this is vio`           | Closing tag not selected  |
| `v\|hello\|v`                | Pipes cut off             |
| `\|v\|a\|v\| \|b\|`          | Stray, unclosed tag       |
| `just plain text`            | No tag to cycle           |
| A span crossing a line break | Tags are single-line only |

Nothing is changed or partially applied.

---

## Rules

- Only the **selected** text is edited
- Opening and closing tags always end up the **same color**
- Span detection uses the same regex as the renderer (`ColorTagPreprocessor.PATTERN`), so editor and render never disagree
- Purely textual: a tag inside backticks still counts, same as the renderer
- With no selection, the key does nothing

---

## Files

| File                        | Role                                         |
|-----------------------------|----------------------------------------------|
| `ColorCycle.java`           | Keybinds + `cycle()` logic                   |
| `VibgyorMapping.java`       | Color order, `nextLetter` / `previousLetter` |
| `ColorTagPreprocessor.java` | `PATTERN` shared with the renderer           |
| `DialogFieldKit.java`       | Attaches it to dialog fields                 |

`ColorCycle.cycle(String, boolean)` is a pure function (returns `null` when invalid), so it's easy to unit test.
