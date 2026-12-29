# CampusWhellie! - Team Rizz~

Android app for the CampusWhellie robot: a phone on top of a 4-wheel ESP32 car.

* **Full AI powered engine** - camera, microphone and speaker run live. Groq and Gemini decide everything (speech, eye emotion, gaze, driving). Nothing is hard-coded.
* **Bluetooth controller** - front, back, left, right, 360 roll and a speed slider.
* **Settings** - connect to the ESP32 over Bluetooth and save/edit the Groq and Gemini API keys.

## Build the APK on GitHub

1. Create a new GitHub repository and upload everything in this folder (keep the `.github` folder).
2. Open the **Actions** tab. The workflow **Build APK** runs on every push (or press *Run workflow*).
3. When it turns green, open the run and download the **CampusWhellie-debug-apk** artifact. Unzip it and install `app-debug.apk` on the phone.

You can also open the folder in Android Studio and press Run.

## First run

1. Team Rizz~ splash, then the permission page. Tap each card, switch the permission on in Settings, come back. The Continue button appears at the bottom.
2. Home > gear icon (top right) > **Connect with ESP32** > tap **ESP32-BOT**. The first time, accept the pairing request.
3. In the same screen, paste your **Groq** and/or **Gemini** key and press **Save**. Use the **Test** buttons to check the key and the model name.
4. Home > **Full AI powered engine** > choose **EYE** or **EYE WITH TERMINAL** > **POWER ON**. Long-press the screen for the power-off button.

## Notes

* Model names are editable in Settings because providers rename models. Defaults: Groq `qwen/qwen3.8-27b`, Gemini `gemini-2.5-flash`. Both must accept images. If a Test button shows a "model not found" error, copy a current vision model name from the provider's docs.
* Groq is tried first; on a rate limit or error the request continues on Gemini with the same shared memory (last 8 exchanges, kept between launches). Use *Clear AI memory* in Settings to wipe it.
* Speech recognition uses the phone's Google speech service and needs internet. Set the voice language (for example `ta-IN`, `hi-IN`) in Settings.
* Keys are stored in the app's private storage on the phone.

## ESP32 protocol

Text lines over Bluetooth SPP: `M,<left>,<right>` (-100..100), `S` (stop), `P` (ping). The ESP32 stops by itself 700 ms after the last command.
