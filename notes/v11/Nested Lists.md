# List Indentation 

**Feature name:** List Indentation (two mechanisms: *nesting* + *hanging indent*)
**Scope:** Markdown rendering in the task-item pane (and the Help tables, which share the renderer)

> Why not just "Hanging Indent"? A hanging indent is only half of this. It is the wrapped-line alignment: wrapped lines sit under the text, not under the bullet. The other half is *nesting*: nested list items sit under their parent's text. "List Indentation" covers both and avoids a clash with *sub-Entry* (an ArkIV term, unrelated to Markdown nesting).

---

## 1. Problem

Test entry (nested bullets and task items under `Help` and `Fixes`, mixed spaces and tabs) renders flat:

1. **No indentation.** `MarkdownVisitor.visit(ListItem)` only inserts the marker and text. It has no nesting depth and sets no `LeftIndent` / `FirstLineIndent`.
2. **Extra blank line** after `Help` and `Fixes`. `visit(Paragraph)` always adds a second `\n` when the paragraph has a next sibling, even when that sibling is a nested list.

Input quirk (not a bug): a line indented 8 spaces under `- Help` is 6 columns past the item's content start. CommonMark treats it as a lazy paragraph continuation, not a nested item, so it joins the `Help` line.

## 2. Locked decisions

| # | Decision                                | Choice                                                                                                     |
|---|-----------------------------------------|------------------------------------------------------------------------------------------------------------|
| 1 | Nesting rule                            | Children start under the **parent's text** (variable indent), not a fixed step per level                   |
| 2 | Gap between parent text and nested list | **Follows the source**: blank line in raw text → one blank line; none → none (reuse `hasBlankLineBetween`) |
| 3 | The 8-space lazy-continuation case      | Left **CommonMark-correct**, no preprocessor normalization                                                 |
| 4 | Depth clamp                             | Cap `LeftIndent` at **~50% of content width** (only when width is known, i.e. > 0)                         |

                                         

## 4. Mechanism

- The visitor keeps a **stack of content indents (px)**, one entry per nested list level.
- Per list item, with `m` = measured width of that item's marker (`"• "`, `"3. "` or `"[ ] "`, each in its own marker attributes):
  - `FirstLineIndent = -m`
  - `LeftIndent = parentContentIndent + m`
  - The marker therefore starts at the parent's text column; wrapped lines align under the item's own text.
- The item's content indent (`parentContentIndent + m`) is pushed for its children and popped afterward.
- **Continuation paragraphs** inside an item: `LeftIndent = item content indent`, `FirstLineIndent = 0`.
- **Measuring** is Swing-free: `doc.getFont(attrs)` → `FontMetrics.stringWidth`.
- `LeftIndent` and `FirstLineIndent` are stored as the **same integer**, so they cancel exactly (`ParagraphView` truncates both to int).
- **Apply paragraph attributes only after the paragraph's terminating `\n` has been inserted.** Swing can copy a paragraph's attributes onto the paragraph created by a split, which would leak the indent into whatever follows.
- **Right-align:** Swing tab stops are measured from the paragraph's left inset, so `applyRightTabStop` subtracts the current `LeftIndent`. This is verified on screen in Phase 3.
- **Spacing rule:** after a paragraph whose next sibling is a nested list, emit a single `\n`; add the extra `\n` only if `hasBlankLineBetween(paragraph, list)`. Paragraph → paragraph inside an item is unchanged.
- **Master switch** `MarkdownRenderer.HANGING_INDENT` (same pattern as `HIDE_MARKERS`). Off = exactly the old output.

## 5. Phases

### Phase 1 — Core indent mechanism
- Add `HANGING_INDENT` in the renderer; indent stack, marker measuring and paragraph attributes in the visitor.
- `MarkdownIndentCheck` (plain `main()` in a separate test folder, no JUnit needed): renders into a `DefaultStyledDocument` and prints `LeftIndent` / `FirstLineIndent` per paragraph.
- Symbols: **B** = bullet marker width, **T** = task marker width `"[ ] "`, **O** = ordered marker width.

| Case                                               | Expected (left / first)              |
|----------------------------------------------------|--------------------------------------|
| `- a`                                              | B / −B                               |
| `- a` → nested `- [ ] b`                           | b: B+T / −T                          |
| `- a` → `1. b`                                     | b: B+O / −O                          |
| Test entry: `Help`                                 | B / −B                               |
| Test entry: Help's task items                      | B+T / −T                             |
| Test entry: `Fixes` (bullet under `Help`)          | B+B / −B                             |
| Test entry: Fixes' children                        | B+B+T / −T                           |
| Test entry: `Precautions` (task item under `Help`) | B+T / −T                             |
| Test entry: its child                              | B+T+T / −T                           |
| Plain paragraph after a list                       | 0 / 0                                |
| Continuation paragraph in a loose item             | item content indent / 0              |
| 20 levels deep, width 400                          | left ≤ 200                           |
| `HANGING_INDENT = false`                           | all 0, text identical to pre-feature |

Also check: displayed text is **identical** to the pre-feature output (spacing is untouched in this phase).
**Exit:** all rows pass, then a quick on-screen look at the test entry.

### Phase 2 — Spacing fix
- Implement the spacing rule from §4.
- Tests: no gap after `Fixes` (no blank in source); gap kept after `Help` (blank in source); paragraph → paragraph in an item unchanged; trailing-blank-line recovery in the renderer unchanged.

### Phase 3 — Right-align interaction
- Subtract `LeftIndent` in `applyRightTabStop`.
- Checks: `>> x >>` on a top-level item, on a nested item, and in a sub-Entry's narrower pane. The text must stay flush right with no wrap.
- If Swing turns out to measure tab stops absolutely, drop the subtraction and note it in the learnings.

### Phase 4 — Live verification in the app (manual checklist)
- [ ] Test entry renders with the expected nesting and no stray blank lines
- [ ] Long nested items wrap under their text, not under the bullet
- [ ] Ordered lists (incl. a start number other than 1) and checked items
- [ ] Mixed spaces/tabs input
- [ ] Collapse/expand, register switch and app restart
- [ ] Ctrl+E shows raw text untouched
- [ ] Help tables unchanged
- [ ] `HANGING_INDENT = false` restores the old look exactly
- [ ] Standing-rule check: `getMutedAttributes` has **exactly one** hit in `MarkdownVisitor.java` (inside `insertMarker`)

### Phase 5 (optional) — Docs
- Add a "Nested lists" row to the Markdown help table; update the roadmap and learnings.

## 6. Standing rules (apply throughout)

- No new syntax markers are introduced, so nothing new goes through `insertMarker`. Do not add any `insertText` + `getMutedAttributes` call.
- Rendered content (bullets, `[ ]`) uses normal `insertText`.
- Terminology: "nested list item" for Markdown nesting; "sub-Entry" stays reserved for ArkIV's own hierarchy.

## 7. Out of scope

- Headings, code blocks or blockquotes inside list items
- Soft-line-break rendering (currently inserts nothing)
- Normalizing odd indentation (decision 3)