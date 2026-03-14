# System Tools Documentation

This document lists all available tools for the Orchestrator, with their English descriptions and parameter schemas.

## Navigation & Location

### `navigate_to`
**Description:** Launches Google Maps navigation to the specified destination.
**Parameters:**
- `destination` (string): Target address or place name.
- `mode` (string): Mode: driving|walking|bicycling|transit (default: driving).

### `get_directions`
**Description:** Gets text directions (steps, distance, duration) without opening Maps.
**Parameters:**
- `destination` (string): Target address.
- `mode` (string): Mode: driving|walking|bicycling|transit (default: driving).

### `search_places`
**Description:** Searches for nearby places (e.g. 'gas station', 'restaurant') and returns a list with coordinates/rating.
**Parameters:**
- `query` (string): Place type or name to search.
- `radius` (integer): Search radius in meters (default 5000).

### `get_current_location`
**Description:** Gets the current device location (latitude, longitude, and address).
**Parameters:** None.

## Organization & Productivity

### `add_todo`
**Description:** Adds a new task to the TODO list.
**Parameters:**
- `title` (string): Task title.
- `description` (string): Optional description.
- `priority` (string): Priority: urgent|high|normal|low (default: normal).
- `deadline` (string): Optional deadline: YYYY-MM-DD.

### `list_todos`
**Description:** Lists active tasks from the TODO list.
**Parameters:**
- `filter` (string): Filter: all|active|completed|urgent (default: active).

### `complete_todo`
**Description:** Marks a task as completed.
**Parameters:**
- `task_id` (string): ID of the task to complete.

### `add_shopping_item`
**Description:** Adds an item to the shopping list.
**Parameters:**
- `name` (string): Item name.
- `quantity` (string): Quantity (e.g. '2 kg', '1 pack').
- `category` (string): Category (e.g. dairy, produce, other).

### `list_shopping`
**Description:** Lists items in the shopping list.
**Parameters:**
- `category` (string): Optional category filter.

### `mark_bought`
**Description:** Marks a shopping item as bought (removes from list).
**Parameters:**
- `item_name` (string): Name of the item to mark as bought.

### `notion_manager`
**Description:** Manages Notion notes and folders. Supports creating, reading, editing, and deleting pages.
**Parameters:**
- [action](file:///home/kysio/Desktop/PersonalAI/android-server/app/src/main/kotlin/com/watchbridge/orchestrator/MemoryManager.kt#180-202) (string): "list_contents", "read_note", "create_note", "append_to_note", "delete_note".
- `parent_id` (string): Parent page ID (folder).
- `page_id` (string): Specific page ID.
- `title` (string): Page title.
- `content` (string): Content to write/append.

### `add_calendar_event`
**Description:** Adds an event to the calendar.
**Parameters:**
- `title` (string): Event title.
- [date](file:///home/kysio/Desktop/PersonalAI/android-server/app/src/main/kotlin/com/watchbridge/orchestrator/MemoryManager.kt#203-215) (string): YYYY-MM-DD.
- `start_time` (string): HH:MM.
- `end_time` (string): HH:MM.
- `description` (string): Optional description.

### `list_calendar_events`
**Description:** Lists upcoming calendar events.
**Parameters:**
- [date](file:///home/kysio/Desktop/PersonalAI/android-server/app/src/main/kotlin/com/watchbridge/orchestrator/MemoryManager.kt#203-215) (string): Date YYYY-MM-DD (default: today).
- `days` (integer): Days to look ahead (default: 1).

### `set_alarm`
**Description:** Sets an alarm for a specific time.
**Parameters:**
- `hour` (integer): 0-23.
- `minute` (integer): 0-59.
- `label` (string): Optional label.

## Communication & Info

### `search_web`
**Description:** Performs deep internet research on a topic. Generates a markdown report. ASYNCHRONOUS.
**Parameters:**
- `research_prompt` (string): Research goal.
- `project_name` (string): Project name (folder).
- `reasoning_effort` (string): "low" or "high".
- `search_recency_filter` (string): "day", "week", "month", "year".

### `list_contacts`
**Description:** Searches contacts by name.
**Parameters:**
- `query` (string): Contact name (partial or full).

### `send_sms`
**Description:** Sends an SMS message.
**Parameters:**
- `phone_number` (string): Recipient number.
- `message` (string): SMS content.

### `get_weather`
**Description:** Gets current weather and forecast.
**Parameters:**
- `latitude` (number): Latitude.
- `longitude` (number): Longitude.
- `city` (string): City name (if coords missing).

### `calculate`
**Description:** Evaluates mathematical expressions.
**Parameters:**
- `expression` (string): Math expression (e.g. "(2+2)*2").

## System & Background

### `manage_scheduler`
**Description:** Manages recurring background tasks (workers).
**Parameters:**
- [action](file:///home/kysio/Desktop/PersonalAI/android-server/app/src/main/kotlin/com/watchbridge/orchestrator/MemoryManager.kt#180-202) (string): "list", "create", "pause", "resume", "cancel".
- `worker_name` (string): Worker to schedule.
- `interval_minutes` (integer): Interval (min 15).
- `schedule_id` (string): ID for management.

### `list_worker_queue`
**Description:** Inspects background worker queue and task status.
**Parameters:**
- `task_id` (string): Optional task ID for details.
