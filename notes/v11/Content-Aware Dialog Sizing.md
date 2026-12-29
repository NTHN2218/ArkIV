# Content-Aware Dialog Sizing

The New Entry, create sub-Entry and Edit dialogs now grow to fit their content. Small entries keep the default size.

## Why
Long, deeply indented nested lists wrapped heavily in the narrow input-Area, which made the indentation hard to read.

## Behaviour
- **Width:** the dialog widens when at least 2 lines would wrap. It grows in steps (100, 120 or 140 columns, from a default of 80), limited to about 85% of the window width.
- **Height:** the input-Area grows with the number of lines, up to 80 rows and within the window.
- **When:** on opening an entry, on pasting and while typing. While typing, a line counts towards the width only after the caret leaves it.
- **Grow-only:** an open dialog never shrinks. The next dialog is sized afresh.
- **Plain paragraphs:** unindented lines too long to fit even the widest step do not trigger widening.
- **Tabs:** shown 4 columns wide (previously 8).

## Implementation
- `DialogWidthCalculator`: decides the width from the text, with no Swing dependency.
- `DialogFieldKit`: `applySmartWidth()` sizes the dialog on open, and `attachSmartWidth()` adjusts it as the text changes.
- `ArkIV`: the three dialog methods call these helpers and allow auto-grow up to 80 rows.