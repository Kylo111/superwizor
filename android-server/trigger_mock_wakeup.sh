#!/bin/bash
# Mock script to simulate Zepp OS watch Side Service POSTing to Localhost Android App Server

# Zmien adres IP na ten swojego telefonu w LAN. Ewentualnie jesli testujesz lokalnie w emulatorze, zostaw 127.0.0.1
HOST="127.0.0.1:8080"

echo "Simulating wake-up ping from Watch Side Service to $HOST..."
curl -X POST http://$HOST/api/briefing/trigger \
     -H "Content-Type: application/json" \
     -d '{
          "timestamp": '$(date +%s000)',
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
              { "model": 1, "start": 1380, "stop": 1440 },
              { "model": 2, "start": 1440, "stop": 1500 }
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
     }'
echo -e "\nPayload sent!"
