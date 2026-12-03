# Whatsapp Android APK

Бұл жоба `https://whatsapp-io.pages.dev` сайтын Android WebView қолданбасына орайды.

Қосымша:
- сайтты WebView ішінде ашады;
- камера мен микрофонға runtime permission сұрайды;
- WebRTC аудио/бейне қоңырауларын қолдауға дайын;
- файл таңдауды қолдайды;
- release APK-ны GitHub Actions арқылы жинайды.

GitHub Actions үшін repository secrets:
- `SAFEINSTALL_KEYSTORE_BASE64`
- `SAFEINSTALL_KEYSTORE_PASSWORD`
- `SAFEINSTALL_KEY_ALIAS`
- `SAFEINSTALL_KEY_PASSWORD`

APK Actions run аяқталған соң `whatsapp-release-apk` artifact ішінде болады.
