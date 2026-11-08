# Marker-Free Rendering

**Scope:** Display side only (the task-item pane). Raw data, saving, and the edit dialog are untouched.
**Files touched:** `MarkdownVisitor.java`, `MarkdownRenderer.java` — `ArkIV.java` needs **no** change
**Depends on:** `ColorTagPreprocessor` and `RightAlignPreprocessor` calls being wired into `MarkdownRenderer.render()`

---

## 1. Goal

When an Entry is shown as a strip on screen, the Markdown syntax markers are **not there at all** — only the formatted result. When the user edits the Entry (Ctrl+E dialog), the raw text with all markers is shown as normal. The stored text never changes.

| Where                               | Shows                                                           |
|-------------------------------------|-----------------------------------------------------------------|
| task-item pane (display)            | Formatted text only — no `**`, `*`, `#`, `` ` ``, `\|v\|`, `>>` |
| Edit / New Entry / Sub-Entry dialog | Raw text, markers visible (already true today)                  |
| JSON / `rawText`                    | Raw text, never modified                                        |


## Current State (Option A — "syntax visible but styled")

Every marker is inserted into the `StyledDocument` through `MarkdownStyles.getMutedAttributes()`: 1pt font, `DIMMED_TEXT` colour (`0x1E1E22`). They are near-invisible but still **physically in the document**.

Consequences of that today:
- Font-renderer "smudge" at 1pt (noted in `MarkdownStyles` — varies by OS/font)
- Markers are present in text selected/copied from the pane
- Document length/offsets differ from what is visible

**Marker insert sites in `MarkdownVisitor.java` — 11 calls across 6 constructs:**

| Construct           | Calls           |
|---------------------|-----------------|
| Heading `#`         | 1               |
| Bold `**`           | 2 (open, close) |
| Italic `*`          | 2               |
| Colour tag `\|v\|`  | 2               |
| Inline code `` ` `` | 2               |
| Right-align `::`    | 2               |

Safe-to-change check done: the only place in `ArkIV.java` that touches rendered-document offsets is `textArea.select(0, 0)` (double-click). Search runs on `rawText`, not the pane. Nothing depends on the document containing the markers.

## 4. Design Decisions (locked)

| # | Decision                   | Choice                                                                                  |
|---|----------------------------|-----------------------------------------------------------------------------------------|
| 1 | Where markers disappear    | At render time only — never in `rawText`                                                |
| 2 | Mechanism                  | Markers are **never inserted** into the document (not hidden by style)                  |
| 3 | Edit mode                  | Existing raw-text dialogs, unchanged                                                    |
| 4 | Character-level search     | Not needed — no offset map                                                              |
| 5 | Copying text from the pane | Allowed to lack markers                                                                 |
| 6 | Control                    | One master switch `MarkdownRenderer.HIDE_MARKERS` (same idea as `MarkdownDebug.ACTIVE`) |
| 7 | Call sites in `ArkIV.java` | Unchanged — switch is read inside `render()`                                            |

## 5. How It Works

```
rawText (unchanged)
   │
   ▼
MarkdownRenderer.render(doc, rawText, width)
   │  preprocessors: |v|..|v| → ^1..^1,  >> x >> → ::x::
   │  PARSER.parse(...)  → AST
   ▼
new MarkdownVisitor(doc, width, HIDE_MARKERS)
   │  every marker goes through ONE choke point: insertMarker(text)
   │     hideMarkers == true  → return (nothing inserted)
   │     hideMarkers == false → insert with getMutedAttributes()  (old behaviour)
   ▼
StyledDocument  →  textArea.setDocument(fresh)
```

One choke point (`insertMarker`) means the feature is a single decision, and rollback is flipping one boolean.

## 6. What Goes, What Stays

| Element                                        | Marker-free mode                                                                                     |
|------------------------------------------------|------------------------------------------------------------------------------------------------------|
| `#` heading marker                             | **Hidden** (size/colour cue remains)                                                                 |
| `**` `*` bold, italic                          | **Hidden**                                                                                           |
| `\|v\|` colour tags                            | **Hidden**                                                                                           |
| `>>` right-align markers                       | **Hidden**                                                                                           |
| Inline-code backticks                          | **Hidden**                                                                                           |
| Inline-code padding spaces                     | **Stay** (they carry the chip background)                                                            |
| Right-align `\t`                               | **Stays** (it is the alignment mechanism, not a marker)                                              |
| Bullet `•`, ordered `1.`                       | **Stay** (rendered content)                                                                          |
| Task-list `[ ]` / `[x]`                        | **Stay** (rendered content)                                                                          |
| Unmatched / malformed markers (e.g. lone `**`) | **Stay visible** — they are plain literal text, which doubles as useful "this didn't parse" feedback |

---

## 7. Phases

### Phase 1 — Core mechanism + automated checks

**1.1 `MarkdownVisitor.java` — add the field**
Location: with the other `private final` fields, directly under `private final int rightEdgePx;`

```java
    private final boolean hideMarkers; // true = syntax markers are never inserted into the document
```

**1.2 `MarkdownVisitor.java` — constructors**
Location: replace the two existing constructors with these three (old signatures keep working and default to the old behaviour).

```java
    public MarkdownVisitor(StyledDocument doc) {
        this(doc, -1, false);
    }

    public MarkdownVisitor(StyledDocument doc, int contentWidthPx) {
        this(doc, contentWidthPx, false);
    }

    public MarkdownVisitor(StyledDocument doc, int contentWidthPx, boolean hideMarkers) {
        this.doc = doc;
        this.rightEdgePx = contentWidthPx;
        this.hideMarkers = hideMarkers;
        this.insertOffset = 0;
        attributeStack.push(MarkdownStyles.getPlainAttributes());
    }
```

**1.3 `MarkdownVisitor.java` — the choke point**
Location: directly after the three `insertText(...)` overloads, before `preview(...)`.

```java
    // Single choke point for every syntax marker (#, **, *, |v|, ::, `). In marker-free mode the
    // marker never enters the document at all, instead of being drawn at 1pt in a near-background colour.
    private void insertMarker(String marker) {
        if (hideMarkers) return;
        insertText(marker, MarkdownStyles.getMutedAttributes());
    }
```

**1.4 `MarkdownVisitor.java` — swap the 11 call sites**
Each line below is replaced in place. Nothing else in these methods changes.

| Method                                | Current line                                                                         | Becomes                                           |
|---------------------------------------|--------------------------------------------------------------------------------------|---------------------------------------------------|
| `visit(Heading)`                      | `insertText(marker, MarkdownStyles.getMutedAttributes());`                           | `insertMarker(marker);`                           |
| `visit(StrongEmphasis)` — open        | `insertText(delimiter, MarkdownStyles.getMutedAttributes());`                        | `insertMarker(delimiter);`                        |
| `visit(StrongEmphasis)` — close       | `insertText(closing, MarkdownStyles.getMutedAttributes());`                          | `insertMarker(closing);`                          |
| `visit(Emphasis)` — open              | `insertText(delimiter, MarkdownStyles.getMutedAttributes());`                        | `insertMarker(delimiter);`                        |
| `visit(Emphasis)` — close             | `insertText(closing, MarkdownStyles.getMutedAttributes());`                          | `insertMarker(closing);`                          |
| `visit(CustomNode)` ColorSpan — open  | `insertText(colorSpan.getOpeningDelimiter(), MarkdownStyles.getMutedAttributes());`  | `insertMarker(colorSpan.getOpeningDelimiter());`  |
| `visit(CustomNode)` ColorSpan — close | `insertText(colorSpan.getClosingDelimiter(), MarkdownStyles.getMutedAttributes());`  | `insertMarker(colorSpan.getClosingDelimiter());`  |
| `visit(Code)` — before literal        | `insertText(ticks, MarkdownStyles.getMutedAttributes());`                            | `insertMarker(ticks);`                            |
| `visit(Code)` — after literal         | `insertText(ticks, MarkdownStyles.getMutedAttributes());`                            | `insertMarker(ticks);`                            |
| `visitRightAlign` — open              | `insertText(rightAlign.getOpeningDelimiter(), MarkdownStyles.getMutedAttributes());` | `insertMarker(rightAlign.getOpeningDelimiter());` |
| `visitRightAlign` — close             | `insertText(rightAlign.getClosingDelimiter(), MarkdownStyles.getMutedAttributes());` | `insertMarker(rightAlign.getClosingDelimiter());` |

**Self-check:** after the edit, searching `MarkdownVisitor.java` for `getMutedAttributes` must find **exactly one** hit — inside `insertMarker`.

**1.5 `MarkdownRenderer.java` — the master switch**
Location: directly under the `PARSER` field.

```java
    /**
     * Master switch (same idea as MarkdownDebug.ACTIVE). true = syntax markers are not drawn at all in
     * the task-item pane; false = old behaviour (markers present at 1pt, near-background colour).
     * rawText and the edit dialogs are unaffected either way.
     */
    public static boolean HIDE_MARKERS = true;
```

**1.6 `MarkdownRenderer.java` — pass it to the visitor**
Location: inside `render(StyledDocument, String, int)`.

```java
        MarkdownVisitor visitor = new MarkdownVisitor(doc, contentWidthPx, HIDE_MARKERS);
```

**1.7 Automated check (Swing-free: `DefaultStyledDocument` only)**
Put in your JUnit folder, or as a scratch `main` like `RightAlignAstTest` if you prefer. Note: `UniversalThemes` static init resolves the `assets` folder, so run it where the app normally runs.

```java
    StyledDocument doc = new DefaultStyledDocument();
    MarkdownRenderer.HIDE_MARKERS = true;               
    MarkdownRenderer.render(doc, input, width);
    String shown = doc.getText(0, doc.getLength());
```

Expected `shown` with `HIDE_MARKERS = true` (verify on first run — these are derived from reading the visitor, not yet executed):

| Input                      | width | Expected                                |
|----------------------------|-------|-----------------------------------------|
| `**bold** text`            | -1    | `bold text\n`                           |
| `# Title`                  | -1    | `Title\n`                               |
| `*it* and \|v\|col\|v\|`   | -1    | `it and col\n`                          |
| `` `code` ``               | -1    | ` code \n`                              |
| `- item`                   | -1    | `• item\n`                              |
| `- [ ] todo`               | -1    | `[ ] todo\n`                            |
| `Buy milk >> due Fri >>`   | 300   | `Buy milk \tdue Fri\n`                  |
| `Buy milk >> due Fri >>`   | -1    | `Buy milk due Fri\n`                    |
| `**unclosed`               | -1    | `**unclosed\n` (literal, stays visible) |
| `\|v\|x\|i\|` (mismatched) | -1    | `\|v\|x\|i\|\n` (literal)               |

Regression check with `HIDE_MARKERS = false`: `**bold** text` → `**bold** text\n`.

**Phase 1 exit:** all rows pass in both modes, and the `getMutedAttributes` self-check shows one hit.

---

### Phase 2 — Live verification in the app

Manual checklist (the Swing side is verified by eye, same approach as the rest of ArkIV):

-[ ] New Entry containing every construct → strip shows no markers; Ctrl+E shows the raw text intact.
-[ ] Edit → Save → strip re-renders marker-free; reopen the dialog, raw text unchanged.
-[ ] Restart the app → Entries loaded from JSON render marker-free (startup path goes through `applyFixedTextWidth` → `renderMarkdown`).
-[ ] Right-aligned span is still flush with the right edge (and still correct inside a sub-Entry's narrower width). Nothing wraps early.
-[ ] Collapse All / Expand All, switching registers → still marker-free.
-[ ] Long unbroken token still breaks mid-word (`WrapLabelView` untouched).
-[ ] Double-click select/deselect still works.
-[ ] Ctrl+F search still finds and jumps (see quirk below).
-[ ] Flip `HIDE_MARKERS = false` → old look returns (rollback proven).

**Phase 2 exit:** all 9 pass.

---

## 8. Known Quirks (accepted, not bugs)

- **Search matches raw text.** Ctrl+F runs on `rawText`, so a query like `**` or `|v|` can match an Entry even though nothing visible matches. Fix later, if wanted, by searching a marker-stripped copy.
- **An Entry made only of markers renders empty.** The 68px minimum height keeps the strip.
- **Copying from the pane omits markers.** Accepted by design.
- **Unmatched markers remain visible.** Intentional (see §6).

## 9. Out of Scope / Deferred

- Reveal-markers-while-selected hybrid (Obsidian-style live preview). Would need a `render(...)` overload taking the flag plus a re-render in `selectThisTask()` / `deselectThisTask()`.
- Real checkbox glyphs instead of `[ ]` / `[x]`.
- Rendered-offset ↔ raw-offset map (only needed for character-level search or click-to-edit-at-caret).
- Per-construct hide toggles.
- Searching against marker-stripped text.

## 10. Rollback

Set `MarkdownRenderer.HIDE_MARKERS = false`. Everything returns to the 1pt dimmed-marker behaviour with no other change.

## 11. Done When

- Phase 1 table passes in both modes; `getMutedAttributes` appears once in `MarkdownVisitor.java`.
- Phase 2 checklist passes (all 9).
- `rawText` and the JSON file are byte-for-byte unaffected by rendering.

## 12. Delivery Notes

- Implementation ships as **full-file replacements** of `MarkdownVisitor.java` and `MarkdownRenderer.java`, built from your **current** copies (upload both before coding, and confirm the two preprocessor calls are wired into `render()`), CRLF preserved.
