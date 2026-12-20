# Сборка
Windows, PowerShell 7, JDK 17 в PATH, ANDROID_HOME с platforms/android-35 и build-tools/35.0.0 либо SDK в .local/sdk. Выполнить ./build.ps1. Скрипт собирает Java через javac, d8, aapt2 и zipalign, создаёт локальный тестовый debug.jks и проверяет подпись APK. Ключ с общедоступным паролем только для тестов. Не публиковать как релиз. Gradle не нужен.
