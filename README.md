# Video to MP3

Offline Android app that pulls the audio out of videos and saves it as MP3.

- Pick one or more videos, or **Share** a video from Gallery/Files to the app.
- Quality: 128, 192, 256 or 320 kbps.
- Output goes to `Music/Video to MP3` on the phone.
- Nothing is uploaded: decoding uses Android's built-in decoders, encoding uses the bundled
  LAME 3.100 encoder (LGPL, source in `app/src/main/cpp/lame`).

## Building
Push to GitHub. The **Build APK** workflow builds the APK and attaches it to the
repo's **Releases → Latest build** page (also available as a workflow artifact).
