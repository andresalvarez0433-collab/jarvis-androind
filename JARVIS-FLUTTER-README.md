# JARVIS Flutter + LiveKit (Android)

This branch isolates the new Flutter/LiveKit Android client from the earlier Kotlin prototype.

## Source used

The mobile client is built from the upstream Flutter starter in [ruxakK/jarvis-voice-butler](https://github.com/ruxakK/jarvis-voice-butler/tree/main/agent-starter-flutter). It supports real-time voice, text, and camera/video tracks when connected to a compatible LiveKit agent.

The matching Python agent and browser automation are in [the upstream project](https://github.com/ruxakK/jarvis-voice-butler). The Android APK alone is only the client; the Python agent must also be deployed and connected to the same LiveKit project.

## Build APK

1. In this repository, open **Settings → Secrets and variables → Actions**.
2. Add a repository secret named `LIVEKIT_SANDBOX_ID` with the LiveKit sandbox ID.
3. Open **Actions → Build JARVIS Android APK → Run workflow** (or push this workflow file to the branch).
4. Download the `JARVIS-LiveKit-Android` artifact from the completed run.

The sandbox ID is a client identifier, not an API key or API secret. Never put LiveKit API secrets or Google API keys in the Android app or commit them to Git.

## Backend requirements

The upstream Python agent requires server-side `LIVEKIT_URL`, `LIVEKIT_API_KEY`, `LIVEKIT_API_SECRET`, and `GOOGLE_API_KEY`. Store these only as secrets in the backend host. The agent uses Gemini realtime and Playwright browser automation. The upstream default voice/persona is British English (Enceladus); changing the agent to Spanish changes the reference behavior.

## Important limitations

- This workflow builds the upstream Flutter client; it does not by itself deploy the Python agent.
- A successful APK build does not prove that voice sessions work until the backend agent and LiveKit token/session configuration are active.
- Always-on wake-word operation while the phone is locked is not provided by this starter and is subject to Android background microphone restrictions.


Build environment note: CI pins Java 17 to match the Android Gradle wrapper used by the upstream Flutter starter.


## Connect the custom Python agent

The Android build sets `LIVEKIT_AGENT_NAME=my-agent` so the client requests this agent rather than the public LiveKit demo agent.

To deploy the matching Python agent, configure these repository Actions secrets (never commit them or paste them into chat):

- `LIVEKIT_URL`
- `LIVEKIT_API_KEY`
- `LIVEKIT_API_SECRET`
- `GOOGLE_API_KEY`

The first three come from the same LiveKit Cloud project that owns the sandbox ID. The Google key is used server-side by Gemini. Then deploy the upstream `jarvis_new` Python agent to LiveKit Cloud using its production deployment guide. The Android app cannot supply or replace these backend credentials.

Security: a Google API key was previously pasted into a chat command. Revoke that exposed key and create a replacement before deploying.
