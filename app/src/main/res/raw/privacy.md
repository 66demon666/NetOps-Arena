# NetOps Arena Privacy Policy

In effect since December 24, 2026. The app is published by the developer warfarellen.

## In short

- The app has no server of its own, no accounts, no ads and no analytics. The developer does not receive your data.
- Your progress, materials and settings are stored on your device.
- AI features are optional. If you turn them on, requests go directly to the service that you chose yourself.

## What is stored on the device

- Progress: solved tasks, scores, the streak of days, bookmarks, your call sign.
- Materials: topics, lessons, tasks and topologies that you created or got from AI.
- Settings, including the “About me” text if you filled it in.
- A log of AI requests with their cost.
- API keys of AI services. They are encrypted with a key from Android’s secure storage.

## What is sent to the AI service

Without an API key the app sends nothing anywhere. When you have entered a key and started an AI feature, the chosen service (for example Google Gemini, OpenAI, DeepSeek or your own server) receives:

- your API key for that service;
- the text of the request: your message or topic and the study materials needed for the answer;
- in the game “My company”: its state, that is the network, people and events;
- details for choosing the difficulty: your level, specialization, strong and weak topics, the “About me” text.

Usually a request is sent when you start a feature yourself. The exception is “My company” with a connected model. The game runs in real time and may request a new event even when the app is closed.

On the usage page the app may ask the service for the balance of your key.

As with any internet connection, the service sees your IP address. From there the data is processed under the rules of that service, so read them before you use it. Do not put passwords, real configurations of work networks or other people’s personal data into requests.

The connection is always encrypted (HTTPS).

## Reading lessons aloud

Lessons are read aloud by the speech engine chosen in the phone’s settings. The app passes the text of the lesson to it. Some engines process speech over the internet; this depends on the engine and its rules.

## Backups

- Android can save app data in your Google account if you turned this on in the phone’s settings. The app excludes AI settings and API keys from that backup.
- “Data backup” in the settings creates a file where you choose. It contains no API keys.

## Permissions

- Internet and network state: requests to the AI service.
- Notifications, background work and keeping the processor awake: so that AI can finish a material while the app is in the background, and the game can report events.
- Background playback: so that lessons can be read aloud with the screen off.
- Start after a reboot: to restore the game’s timers.

## How to delete the data

Uninstall the app or clear its data in Android settings. The copy in your Google account is deleted in the backup settings. Data already sent to an AI service is deleted under the rules of that service.

## Children

The app is made for professionals and students and is not intended for children under 13.

## Changes and questions

A new version of the policy appears together with an app update and in its repository. You can ask questions in Issues: https://github.com/66demon666/NetOps-Arena/issues
