# Language, Translation, and Visual Understanding

Status: product design and preference foundation. No translation engine is claimed to be implemented yet.

## Product principles

- Application display language and translation target language are separate settings.
- The original Telegram message is never silently replaced by a translation.
- Translation is on-demand by default; per-chat auto-translation is an explicit opt-in.
- Show source language, target language, and translated text. Keep a one-tap path to the original.
- Never send private media to an external OCR/translation service without a clear disclosure and user action.
- Cache translations locally with a clear-cache control. Do not put translated content into the owner's archive by default.
- Respect Telegram protected content and one-time media restrictions. Never bypass them to obtain OCR input.
- Clearly label uncertain OCR words and allow the user to correct extracted text before translation.

## Planned capabilities

### Interface localization
- Arabic first, then complete English and Turkish localizations.
- Use Android resource-based strings rather than scattered hard-coded labels.
- Support RTL/LTR layout, date/number formatting, accessibility labels, and locale-aware pluralization.
- Do not expose a locale as selectable until the whole core flow is translated and tested.

### Chat translation
- Translate an individual message, selected messages, or a conversation view.
- Optional per-chat target language and per-chat auto-translation.
- Display original and translation together, with copy-original, copy-translation, and report-bad-translation actions.
- Preserve message order, sender identity, timestamps, entities, and links.
- Translate captions and text messages; do not alter Telegram message content or send translations automatically.

### Text inside images (OCR)
- User explicitly chooses "Extract text / Translate image".
- OCR the user-accessible local image file only.
- Detect script/language, preserve line grouping where possible, and show confidence/uncertain spans.
- Offer side-by-side original text and translation; optional overlay preview is non-destructive.
- Let users copy text, translate a selected region, or save a translated copy separately.
- Support Arabic script as a first-class OCR requirement; do not assume Latin-only OCR is sufficient.

### Documents and audio
- PDF/document text extraction where technically supported; preserve page references.
- Speech-to-text for voice messages only after user action, then translation.
- Keep original audio and original transcript accessible.
- No claim of live interpretation until latency, accuracy, and battery usage are tested.

## Technical work before activation

1. Choose an OCR stack with tested Arabic, Latin, Turkish, and common scripts; benchmark on real screenshots and photos.
2. Choose an on-device translation option where feasible, and an explicitly consented remote fallback only if necessary.
3. Define model download sizes, offline availability, CPU/RAM/battery impact, and deletion controls.
4. Add robust tests for mixed RTL/LTR, emojis, usernames, URLs, code blocks, multi-line image text, and poor-quality images.
5. Build the UI only after the engine interfaces and failure states are defined.
6. Do not mark a language or media type as supported until end-to-end tests pass.

## Current implementation state

- The settings page has a preferred translation-language selector saved locally.
- Arabic is the only fully available interface language at this stage.
- English and Turkish are explicitly marked as in preparation, not selectable.
- Automatic translation, OCR, document translation, and audio translation are roadmap items, not working features.
