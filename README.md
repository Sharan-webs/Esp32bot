# CampusWhellie v5 - Team Rizz~

A phone on a four-wheel ESP32 car, with a humanoid-style brain.

## What is new
* **Own ears**: an always-open mic and an offline model (Vosk, Indian English) inside the app. No beeps. Groq Whisper optionally double-checks.
  Other languages (for example ta-IN) need a Groq key.
* **Talks while thinking**: each sentence is spoken as soon as the model writes it.
* **Many free models**: Groq, Gemini, Cerebras, OpenRouter and your own LLM. A slow model gets a second one racing it.
* **Memory**: recent chat, lasting facts, a diary, and the driven path ("go back the way you came").
* **Body**: moods, eyes, mouth, gestures, driving, reminders.
* **One voice**, the same offline voice every time.

## Keys (all have free tiers; limits change)
console.groq.com, aistudio.google.com, cloud.cerebras.ai, openrouter.ai. Settings > Test shows which models work.

## Your own LLM (optional)
Run an OpenAI-compatible server on the same phone, for example llama.cpp's `llama-server -m model.gguf --port 8080`
in Termux. In Settings > My own LLM keep the address and type any model name. Only localhost is allowed over plain http.
A small model on a phone is usually slower and less clever than the free online ones.

## Using it
Tap the face to interrupt. Long-press for power off. While it speaks, its ears are closed so it does not hear itself.

## Build
Push to GitHub, open **Actions**, download the APK. The first v5 install needs the old app removed once.

## ESP32 protocol (unchanged)
`M,<left>,<right>` (-100..100), `S`, `P`.
