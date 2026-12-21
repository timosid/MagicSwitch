# Сборка

## APK

Windows, PowerShell 7, JDK 17 в PATH, ANDROID_HOME с platforms/android-35 и build-tools/35.0.0 либо SDK в .local/sdk. Из корня запустите

```powershell
./build.ps1
Get-FileHash ./MagicSwitch.apk -Algorithm SHA256
```

Скрипт собирает Java 11 через javac, d8, aapt2 и zipalign, создаёт локальный тестовый debug.jks и проверяет подпись APK. Ключ с общедоступным паролем только для тестов. При обновлении 0.1 нужен тот же файл ключа. Не публикуйте этот APK как релиз. Gradle не нужен. Выходные файлы в out/ и корне не входят в Git.

## Стенд

Нужны Python 3.10+ и QEMU с qemu-system-aarch64. На этой машине использовались [QEMU Windows](https://qemu.weilnetz.de/w64/) 11.2.0, дистрибутив qemu-w64-setup-20261218.exe, распакованный в .local/qemu после сверки SHA-512. Для другой установки задайте -Qemu в scripts/bench.ps1.

Скрипт scripts/fixtures.ps1 скачивает только два rootfs, а с -Bench также [ядро Debian arm64](https://deb.debian.org/debian/dists/trixie/main/installer-arm64/current/images/) и Temurin 17 JRE Linux AArch64 для POSIX-теста. SHA-256 закреплены. Загрузки занимают около 144 МБ. Ссылки current могут со временем измениться. При несовпадении хеша сборка стенда остановится. Не подменяйте хеш без повторной проверки нового источника. Скрипт не устанавливает пакеты в Windows. Для CLI без POSIX-теста достаточно .local/fixtures/debian.tar.gz и .local/linux.

Архив исходников не включает APK, SDK, ключ, сторонние бинарные файлы, дистрибутивы и initramfs. Они остаются локальными и регулируются соответствующими лицензиями.
## 0.3 — нативный помощник и терминал

Для сборки APK требуется NDK 27.2.12479018 в ANDROID_NDK_HOME, ANDROID_HOME/ndk/27.2.12479018 или .local/sdk/ndk/27.2.12479018. Скрипт build.ps1 вызывает scripts/native.ps1. Скомпилированные PIE для arm64-v8a и x86_64 упаковываются как libmsguest.so в каталоги соответствующих ABI. Android извлекает их в nativeLibraryDir. Гостевой код не копируется туда. Проверяйте версию подписи после каждой сборки.

Для воспроизведения отдельного Android-теста запустите scripts/translator.ps1, затем scripts/build-smoke.ps1 .local/fixtures/debian.tar.gz. Нужны Python 3 и tar.exe. Статический переводчик берётся из Debian qemu-user 10.0.13+ds-0+deb13u1+b1 с проверкой SHA-256 пакета и файла. Этот компонент нужен только для теста на x86_64. Он не включён в основной APK или ZIP исходников. Тестовый out/Smoke.apk с образами предназначен для локального использования. При распространении см. [исходники и лицензии QEMU](https://sources.debian.org/src/qemu/) и лицензии компонентов Debian.


## 0.4

Для APK команды те же. Графический тест отдельно описан в [WESTON.md](docs/WESTON.md) и не является зависимостью сборки. Тестовые файлы /home сохраняются в данных установленного приложения. При обновлении используйте прежний ключ подписи.
