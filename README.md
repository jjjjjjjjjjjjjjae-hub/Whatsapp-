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

Қоңырау кезінде сайт камера немесе микрофон сұраса, APK Android жүйесінің native
рұқсат диалогын көрсетеді. Рұқсат берілгенде ғана WebView-ге аудио/бейне ресурсы
беріледі; бас тартылса, сұрау қабылданбайды.

## Авто-жақарту

Қосымша GitHub-тағы соңғы Release нұсқасын тексереді. Жаңа `whatsapp-release.apk`
табылса, қолданушыға жаңарту диалогы көрсетіледі. Қолданушы растағаннан кейін ғана
файл жүктеліп, Android-тың ресми орнату экраны ашылады. Орнату Android жүйесінде
қолданушының соңғы растауынан кейін орындалады.

## Localhost сынағы

Debug APK-ға тест URL-ін `start_url` extra арқылы беруге болады:

```bash
adb shell am start -n kz.whatsapp.app/.MainActivity \
  --es start_url http://10.0.2.2:5173
```

Мұнда `10.0.2.2` — Android Emulator ішінен компьютердің localhost адресі.
Нақты телефонда оның орнына компьютердің жергілікті желідегі IP адресін қолданыңыз.
Production APK әдепкіде `https://whatsapp-io.pages.dev` адресін ашады.
