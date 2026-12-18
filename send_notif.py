import glob
import json
import time
import requests
from google.oauth2 import service_account
from google.auth.transport.requests import Request

json_files = glob.glob("*.json")
if not json_files:
    print("Error: Is folder me koi .json file nahi mili!")
    exit(1)

SERVICE_ACCOUNT_FILE = json_files[0]
print(f"Using JSON file: {SERVICE_ACCOUNT_FILE}")

with open(SERVICE_ACCOUNT_FILE, "r") as f:
    project_id = json.load(f).get("project_id")

if not project_id:
    print("Error: JSON file me project_id nahi mila.")
    exit(1)

SCOPES = ["https://www.googleapis.com/auth/firebase.messaging"]
credentials = service_account.Credentials.from_service_account_file(
    SERVICE_ACCOUNT_FILE, scopes=SCOPES
)
credentials.refresh(Request())
access_token = credentials.token

url = f"https://fcm.googleapis.com/v1/projects/{project_id}/messages:send"
headers = {
    "Authorization": f"Bearer {access_token}",
    "Content-Type": "application/json; UTF-8",
}

notifications = [
    {
        "title": "ध्वनि TTS अभी टेस्टिंग मोड में है! 🎙️",
        "body": "नमस्ते! ध्वनि TTS वर्तमान में टेस्टिंग मोड में चल रहा है। यदि कोई भी समस्या आती है, तो कृपया हमें रिपोर्ट करें और फीडबैक दें। तेज़ सपोर्ट के लिए हमारे YouTube, सोशल मीडिया, WhatsApp और Telegram ग्रुप्स/चैनल से जुड़ें। किसी भी फिक्स के लिए हमें ईमेल या WhatsApp करें।"
    },
    {
        "title": "Dhwani TTS is in Testing Mode! 🎙️",
        "body": "Hello! Dhwani TTS is currently in testing mode. If you face any issues, please report them and share your feedback. Stay connected via our social media and YouTube channel, and join our WhatsApp & Telegram groups/channels for faster support. Reach out via Email or WhatsApp for fixes."
    }
]

for notif in notifications:
    payload = {
        "message": {
            "topic": "all",
            "notification": {
                "title": notif["title"],
                "body": notif["body"]
            }
        }
    }
    response = requests.post(url, headers=headers, json=payload)
    print("Status:", response.status_code, "| Response:", response.text)
    time.sleep(5)
