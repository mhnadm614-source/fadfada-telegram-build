# Scheduled Messaging — Feature Specification

## Goal
Allow the account owner to compose a message, choose Telegram conversations, and schedule one-time or recurring delivery with a clear history and reliable pause/edit/cancel controls.

## Recipient selection
- Individual private chats and contacts.
- One or multiple groups.
- A selectable "all eligible groups" or "all eligible private chats" convenience selection.
- Mixed custom selection, with exclusions and a final recipient review.
- Never infer consent from a contact-list entry alone. Bulk campaigns must be limited to conversations where the user is permitted to post and recipients reasonably expect the message; do not provide unsolicited-spam workflows.

## Message composer
- Text first; later support photo, video, document, caption, and album where TDLib supports the media type.
- Preview and recipient count before saving.
- Preserve formatting/entities where possible.
- Show a clear summary of content, destinations, schedule, and recurrence before confirmation.

## Timing
- One-time date/time.
- Recurrence presets: 5, 10, 15, 30, or 60 minutes; daily; weekly.
- Custom interval and selected weekdays/time window.
- Start/end date or maximum send count.
- Time zone shown explicitly; handle daylight-saving changes.
- A five-minute interval is best-effort in Android background conditions. Exact background timing cannot be promised: Android Doze/battery restrictions and service limits apply. Use an ongoing foreground notification for short-interval active schedules where platform policy permits; otherwise explain possible delays. WorkManager periodic work has a 15-minute minimum and is not suitable for exact five-minute recurrence.

## Schedule manager
- List upcoming, active, paused, completed, and failed schedules.
- Edit content, recipients, interval, and end conditions.
- Pause/resume/cancel.
- Per-recipient delivery result and timestamp; retry only eligible transient failures.
- Persist schedules locally (Room) so they survive process death/reboot; restore only after session validity and user permission are rechecked.
- Do not store Telegram auth keys or message content in logs/analytics.

## Delivery architecture
- Use the official TDLib client layer for chat discovery, permission checks, message composition, sending, and Telegram error handling.
- One schedule record contains an immutable schedule ID, content/media reference, selected chat IDs, recurrence rule, next-run time, state, and counters.
- A single scheduler coordinator claims due jobs transactionally to prevent duplicate sends after process restarts.
- Send to a bounded batch, record each chat result independently, and advance the next-run time only after the run is accounted for.
- Respect TDLib/Telegram flood-wait responses and server rate limits. Never evade rate limits by rotating accounts, proxies, or identities. Pause the affected schedule and show the retry-after time.
- Validate that the user can still post in each destination immediately before sending; skip inaccessible chats and report why.
- Native Telegram scheduled sending can be used for supported one-time sends; recurring schedules remain app-managed and require the app/session to be available.

## Safety and user control
- Require explicit final confirmation before activating a schedule, especially for all-chat selections.
- Show a warning and recipient count for broad selections; require the user to review destinations and exclusions.
- Provide a global "pause all scheduled messages" control.
- No hidden sending: show an ongoing notification while a short-interval foreground schedule is actively operating.
- Never send to chats where the account is blocked, banned, lacks posting rights, or where the action would violate Telegram limits or applicable rules.
- Avoid duplicate delivery using per-schedule/per-chat execution records and idempotent local state.

## Acceptance tests
1. One-time message reaches only the selected test chat at the chosen time.
2. A recurring schedule sends once per interval and never duplicates after process death/reboot.
3. Pause, resume, edit, and cancel take effect before the next dispatch.
4. A chat that loses posting permission is skipped and reported without stopping unrelated eligible chats.
5. Flood-wait pauses dispatch and displays the server-provided retry time; no rate-limit bypass is attempted.
6. Broad recipient selection requires review and confirmation.
7. Schedules remain visible after app restart and are not dispatched while the Telegram session is invalid.
8. Android background timing limitations are explained honestly; no exact five-minute guarantee is displayed unless the platform can actually provide it.
