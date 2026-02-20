# Morning Report API Developer Documentation

This document describes the structure and content of the JSON payload sent by the Zepp OS Watch via the Side Service to your backend server upon the user's awakening. 

The report combines data collected at two different times:
1.  **Late Night (e.g., 23:50):** Daily statistics (Steps, PAI, Heart Rate Summary, Stress) to ensure no data is lost before the midnight reset.
2.  **Morning (Wake up event):** Sleep data from the night and any recorded workouts from the previous day.

## Endpoint Expectation
Your backend should expose an endpoint (e.g., `POST /api/morning-report`) capable of accepting `application/json` payload.

## JSON Payload Structure

```json
{
  "timestamp": 1708456200000,
  "device": {
    "vender": "zepp",
    "appName": "Watch Wake"
  },
  "yesterday_stats": {
    "steps": 12450,
    "pai": {
      "today": 12,
      "total": 85
    },
    "heart_rate": {
      "resting": 58,
      "daily_summary": {
         "resting": 58,
         "minimum": 50,
         "maximum": 165,
         "average": 72
      }
    },
    "stress": {
       "today_summary": {
         "minimum": 12,
         "maximum": 88,
         "average": 35,
         "relaxTime": 400,
         "normalTime": 200,
         "mediumTime": 50,
         "highTime": 10
       }
    },
    "blood_oxygen": {
      "last_day_average": 98
    }
  },
  "sleep_data": {
    "score": 85,
    "time_in_bed": 480, 
    "sleep_stages": [
      {
        "model": 1, 
        "start": 1380, 
        "stop": 1440
      },
      {
        "model": 2, 
        "start": 1440,
        "stop": 1500
      }
    ]
  },
  "workouts": [
    {
      "type": 1,
      "startTime": 1708420000000,
      "duration": 3600,
      "distance": 5.2,
      "calories": 450
    }
  ]
}
```

## Field Definitions

### `timestamp` (Number)
The Unix timestamp (in milliseconds) when the report was generated and sent.

### `device` (Object)
Information about the device sending the report.

### `yesterday_stats` (Object)
Metrics captured shortly before midnight the previous day.
*   **`steps` (Number):** Total steps taken.
*   **`pai` (Object):**
    *   `today` (Number): PAI points earned that day.
    *   `total` (Number): Total rolling 7-day PAI score.
*   **`heart_rate` (Object):**
    *   `resting` (Number): Resting heart rate for the day.
    *   `daily_summary` (Object): Contains `minimum`, `maximum`, and `average` heart rates.
*   **`stress` (Object):** 
    *   `today_summary` (Object): Contains `minimum`, `maximum`, and `average` stress levels, plus time spent (in minutes) in different stress zones (`relaxTime`, `normalTime`, `mediumTime`, `highTime`).
*   **`blood_oxygen` (Object):**
    *   `last_day_average` (Number): Average SpO2 percentage for the day.

### `sleep_data` (Object)
Metrics about the sleep session that just concluded.
*   **`score` (Number):** Zepp's proprietary sleep quality score (0-100).
*   **`time_in_bed` (Number):** Total duration in bed in minutes.
*   **`sleep_stages` (Array of Objects):** Chronological breakdown of sleep phases.
    *   `model` (Number): Identifies the phase. Common values: `1` (Awake), `2` (REM), `3` (Light Sleep), `4` (Deep Sleep). *Note: Exact enum values should be mapped using `getSleepStageModel()` on the device.*
    *   `start` (Number): Start time of the phase, represented as minutes from 0:00 of the day the sleep started.
    *   `stop` (Number): End time of the phase, represented as minutes from 0:00.

### `workouts` (Array of Objects)
A list of workouts completed during the previous day. May be empty `[]`.
*   **`type` (Number):** Zepp OS internal ID representing the sport type (e.g., 1 for Running, 2 for Walking).
*   **`startTime` (Number):** Unix timestamp (in milliseconds) when the workout started.
*   **`duration` (Number):** Total duration of the workout in seconds.
*   **`distance` (Number - Optional):** Distance covered in kilometers or miles (depending on device settings). Not present for all workout types.
*   **`calories` (Number - Optional):** Calories burned. Not present or accurate for all workout types natively exposed via `getHistory()`.
