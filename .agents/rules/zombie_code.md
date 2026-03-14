---
description: List of unused, dead, or stub code in the WatchBridge codebase. DO NOT USE OR IMPORT any item listed here.
---

# Zombie Code — DO NOT USE OR IMPORT

## Dead / Stub Kotlin Classes

| File | Class | Reason |
|------|-------|--------|
| `tools/impl/AudioWorkerInterface.kt` | `AudioWorkerInterface` | Never imported anywhere. Zero references. |
| `tools/impl/RssWorkerTool.kt` | `StandaloneRssWorkerTool` | Returns hardcoded fake data. Not a real RSS parser. |
| `tools/impl/CalendarAndToDoTool.kt` | `StandaloneCalendarAndToDoTool` | Returns hardcoded fake data. Not connected to real sources. |
| `workers/ScheduledWorkerRunner.kt` | `ScheduledWorkerRunner` | Stub — `doWork()` only logs. Has `TODO: Dispatch actual work`. |

## Legacy UI (Superseded by ChatActivity)

| File | Type | Reason |
|------|------|--------|
| `ui/MessagesActivity.kt` | Activity | Superseded by `ChatActivity` (LAUNCHER). Only ref: import in `WatchBridgeService.kt`. |
| `ui/MessagesAdapter.kt` | Adapter | Used only by `MessagesActivity`. |
| `res/layout/activity_messages.xml` | Layout | Used only by `MessagesActivity`. |
| `res/layout/item_message.xml` | Layout | Used only by `MessagesAdapter`. |

## Debug / Test Scripts (Archived)

Not CI-integrated. One-off iteration scripts (now in `archive/`):

- `archive/parse_debug.py` / `_v2` / `_v3` / `_v4`
- `archive/test_audio_worker.py` through `_v5`
- `archive/test_json.py` / `2` / `3` / `4`
- `archive/test_prompt.py` / `_direct` / `_v2`
- `archive/tts_test.py`, `archive/test_podcast.mp3`
- `archive/android-server/test_azure_tts.py`, `archive/android-server/verify_api_keys.py`, `archive/android-server/trigger_mock_wakeup.sh`

## Commented-Out Code

| File | Line | Content |
|------|------|---------|
| `WatchBridgeService.kt` | 65–66 | Commented-out `mediaPlayer` field (duplicate of line 115) |
