## 0.6.5

Сборка через scripts/build-local.ps1 с SDK 35. Проверка подписанного APK через python tests/local_apk.py out/MagicSwitch-Local-0.6.5.apk. Для проверки лабораторных пакетов после build.ps1 запустите python scripts/lab-pack.py. Для режима без XFCE восстановлен размер массива пикселей 480 × 320. Контрольные суммы исходных пакетов не менялись.

## 0.6.4

Сборка Local через scripts/build-local.ps1 как для 0.6.3. Проверка через python tests/local_apk.py out/MagicSwitch-Local-0.6.4.apk. Диагностический native/kms.c собирается отдельно clang из NDK с --target=aarch64-linux-android29. Не включайте native/kms-vm.c в APK.

Для отдельного теста прямого дисплея после подготовки ARM64 QEMU и сборки MagicSwitch.apk нужны модули того же ядра Debian. В PowerShell из корня проекта

    curl.exe -fSL "https://deb.debian.org/debian/pool/main/l/linux/linux-image-6.12.117+deb13-arm64-unsigned_6.12.117-1_arm64.deb" -o .local/display64.deb
    python scripts/gui-test.py --kms

scripts/kms.py сверяет SHA-256 архива с cc5be026b4113d670d4355f719b7a0103297a36e59717e45a89d0fbd985af041 из индекса Debian trixie arm64. При удалении версии с зеркала нужен тот же архив из Debian Snapshot. Не смешивайте версии модулей и ядра.

## 0.6.3

Сборка как для 0.6.2 через scripts/build-local.ps1. Проверка подписанного файла через python tests/local_apk.py out/MagicSwitch-Local-0.6.3.apk. scripts/embed-desktop.py включает graphics/bridge.py. Для исполнения моста в Debian нужен python3.

## Local 0.6.2

Сборка как для 0.6.1. Проверка через python tests/local_apk.py out/MagicSwitch-Local-0.6.2.apk.

# Сборка

0.6.1. ./scripts/build-local.ps1 -Sign с MS_SESSION_KEY и MS_SESSION_PASSWORD создаёт out/MagicSwitch-Local-0.6.1.apk. Используются заголовки Weston из scripts/graphics.ps1. Сценарий и модуль 800×480 встраиваются scripts/embed-desktop.py.

0.6.0. ./scripts/build-local.ps1 -Sign с MS_SESSION_KEY и MS_SESSION_PASSWORD создаёт out/MagicSwitch-Local-0.6.0.apk. Без подписи out/local-unsigned.apk. Для профиля администратора используется native/admin.c.

0.5.9. PowerShell 7, JDK 17, SDK 35, NDK 27.2.12479018. ./scripts/build-local.ps1 создаёт out/local-unsigned.apk. Для -Sign укажите MS_SESSION_KEY и MS_SESSION_PASSWORD. Результат out/MagicSwitch-Local-0.5.9.apk. Комплект Weston отдельно по docs/LOCAL059.md.

0.5.8. ./scripts/build-session.ps1 -Sign создаёт out/MagicSwitch-SessionLab-0.5.8.apk. Отдельная сборка теста CLI описана в docs/HONOR058.md.

0.5.7. scripts/build-session.ps1 собирает также native/ramfb.c через scripts/display-build.ps1 и включает ELF в assets. Это прошивка виртуальной платы QEMU.

0.5.6. Сборка ./scripts/build-session.ps1 -Sign. Для первого из трёх стендовых запусков добавьте .local/linux-v1 по docs/SESSION.md.

В текущей ветке подписанный Session Lab собирается как out/MagicSwitch-SessionLab-0.5.5.apk. Для воспроизведения 0.5.4 используйте тег v0.5.4.

0.5.4 Session Lab собирается командой ./scripts/build-session.ps1 в PowerShell 7. Для -Sign укажите MS_SESSION_KEY и MS_SESSION_PASSWORD. Требования и проверка байтов приведены в [SESSION](docs/SESSION.md).

## Отдельная диагностика 0.5.3 r4

Windows, PowerShell 7, JDK 17, Python 3.10+, platforms/android-35, build-tools/35.0.0 и NDK 27.2.12479018. Задайте ANDROID_HOME или используйте .local/sdk. Без параметров сборка создаёт out/probe-unsigned.apk, включает обе ABI и проверяет состав манифеста, DEX и импорты ELF. Чтение /proc/config.gz использует системную libz. Образы гостя не нужны.

```powershell
./scripts/probe-test.ps1
./scripts/build-probe.ps1
./scripts/supervision-test.ps1 -BuildOnly
```

Для подписи задайте MS_PROBE_KEY с путём к хранилищу одного ключа и MS_PROBE_PASSWORD с паролем ключа и хранилища. Храните их вне репозитория и журналов сборки. Обновление установленного приложения требует той же подписи. Для проверки уже подписанного выпуска пропустите строку с -Sign и поместите APK в out. Сравнение проверяет байты манифеста, ресурсов, DEX и обеих библиотек. Для него используйте ту же версию инструментов и исходного кода.

```powershell
./scripts/build-probe.ps1 -Sign
$apk="out/MagicSwitch-RootProbe-0.5.3.apk"
$b=if($env:ANDROID_HOME){"$env:ANDROID_HOME/build-tools/35.0.0"}else{"./.local/sdk/build-tools/35.0.0"}
& "$b/apksigner.bat" verify --verbose --print-certs $apk
& "$b/zipalign.exe" -c -P 16 4 $apk
python tests/probe_apk.py $apk "$b/aapt2.exe" --compare out/probe-unsigned.apk
Get-FileHash $apk -Algorithm SHA256
```

См. [проверки на отдельном AVD](TESTING.md). Исполняемый файл SupervisionBench не входит в APK.

## Полная сборка APK 0.5 для стенда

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

## 0.5

Для build.ps1 нужны также Python 3.12+ и tar.exe из Windows с поддержкой deb и xz. Скрипт scripts/graphics.ps1 получает исходники Weston 14.0.2 и выбранные пакеты Debian trixie. В scripts/gui-arm64.lock и scripts/gui-amd64.lock закреплены пути и SHA-256. Сборка формирует два нативных модуля и две сжатые файловые системы в assets. Пакеты хранятся в .local, кэш можно использовать при повторных сборках. Завершите проверкой `python tests/bundle.py`. В CI требуется только сборка и проверка содержимого. Эмулятор и графический стенд запускаются локально.

MIT в корне относится к авторскому коду MagicSwitch. Для стороннего кода действуют его собственные лицензии. Уведомления из обычных файлов copyright пакетов попадают в assets/notices. Это тестовая сборка для локального использования. До публичной раздачи готовых APK необходимо проверить полный состав лицензий, включая ссылки на общие файлы copyright пакетов Debian, и предоставить соответствующие исходники и материалы для пересборки. В Git публикуются исходники проекта и инструкции сборки.

## 0.5.1 · публикация

Скрипты scripts/build-inspect.ps1 и scripts/build-lab.ps1 без параметров собирают неподписанные APK в out и проверяют их состав. Второй требует NDK. Для параметра -Sign задайте переменные среды MS_INSPECT_KEY и MS_INSPECT_PASSWORD либо MS_LAB_KEY и MS_LAB_PASSWORD. KEY указывает на локальное хранилище с единственным ключом подписи, пароль ключа совпадает с паролем хранилища. Храните их вне Git. Для обновлений используйте тот же ключ. У сборок разные идентификаторы и сертификаты. [Установка и ограничения](docs/ISOLATION.md).
