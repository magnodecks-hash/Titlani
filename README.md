# Titlani

**Aplicación Android 100% sin internet, sin servidores y cifrada de extremo a extremo.**

> *"Aplicación para comunicarse 100% bajo encriptación, sin internet, sin servidores, sin ojos sobre ti ni compañías."*
>
> **Creado por:** Munchi El Travieso · **100% gratis**

---

## ¿Qué hace Titlani?

- **Cero internet y cero servidores:** No solicita el permiso `android.permission.INTERNET` en `AndroidManifest.xml`. Vive completamente dentro de tu teléfono.
- **Red Mesh Bluetooth LE + Wi-Fi Direct:** Los mensajes saltan cifrados de celular en celular (configurable a `10`, `25` o `50` saltos) para llegar incluso a otra colonia o ciudad.
- **Identidad estilo blockchain (256 bits):** Cada celular genera localmente su propio par `Ed25519` + `X25519` (`tit1_...`). La llave privada jamás sale del dispositivo.
- **Privacidad real en grupos:** En los grupos de comunidad los demás solo ven tu nombre elegido y un seudónimo único por grupo; tu llave directa nunca se expone. Para chatear en privado con alguien del grupo, tocas su nombre y envías una solicitud cifrada.
- **Sin caducidad por tiempo:** Tus mensajes no expiran por horas ni días. El buzón de reenvío se controla por espacio (`20 / 50 / 100 MB`), protege los mensajes marcados como **Importantes (`!`)** y se limpia automáticamente al recibirse confirmación de entrega (`ACK`).
- **Cámara QR 100% offline:** Escanea y genera códigos QR con CameraX + ZXing sin Google Play Services.
- **Español e Inglés al instante:** Idioma nativo en español, con botón rápido `ES | EN` en la pantalla principal y selector en **Ajustes**.
- **Máxima compatibilidad Android:** Compatible desde **Android 5.0 (API 21)** hasta **Android 15+ (API 35)**, incluyendo modo **Letra grande** pensado para edades de 5 a 80 años.

---

## Cómo descargar tu APK desde el celular (sin computadora)

Este repositorio incluye un flujo automático en `.github/workflows/build-apk.yml`:

1. Sube este proyecto a tu cuenta de GitHub.
2. En GitHub (desde el navegador de tu celular), entra a la pestaña **Actions**.
3. Abre la ejecución más reciente de **Compilar APK de Titlani**.
4. Al terminar (~3 minutos), descarga el archivo **`Titlani-APK`**, descomprímelo e instala **`app-debug.apk`** en tu teléfono Android.
