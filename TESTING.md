# Проверка 0.5

Для 0.5 выполните также [инструкции для Surface и XFCE](docs/SURFACE.md). Все Android-тесты гостей предназначены исключительно для отдельного AVD.

Все команды выполняются в PowerShell 7 из корня проекта. Подробные требования в BUILD.md.

## Проверка 0.5

Для 0.5 выполните также [инструкции для Surface и XFCE](docs/SURFACE.md). Все Android-тесты гостей предназначены исключительно для отдельного AVD. на двух архитектурах

После подготовки SDK, NDK и отдельного загруженного userdebug AVD, как описано ниже, выполните

```powershell
./scripts/fixtures.ps1 -Bench
./scripts/translator.ps1
./scripts/test.ps1
./scripts/bench.ps1 -Posix
./scripts/arm-test.ps1
./build.ps1
./scripts/build-smoke.ps1 .local/fixtures/debian.tar.gz
./scripts/terminal-test.ps1 -Serial emulator-5574 -Install
python scripts/weston.py
```

Два запуска помощника обязательны. Для ручного режима повторите avd-session.ps1 при TERMINAL_OPEN_2. Тест проверяет isatty, stty size, отправку частей строки, прерывание ввода и новый сеанс после остановки. Во второй сессии проверяются сохранённый файл в /home и отсутствие старого /tmp/answer. POSIX-тест проверяет отдельное удаление home с вложенной ссылкой наружу. [Зависимости и проверка Weston](docs/WESTON.md).

## Проверки на хосте

```powershell
./scripts/fixtures.ps1
./scripts/test.ps1
```

tests/Test.java проверяет импорт двух настоящих архивов, повреждённый вход, прерывание чтения, нехватку места и отсутствие остатка incoming.part. tests/RootfsTest.java проверяет оба rootfs и 18 отрицательных сценариев, включая обход путей, выход по ссылке, подмену каталога, специальные файлы, PAX, неверный ELF, размеры, заголовок и несовпадающий SHA-256. [Результаты](docs/results/host.txt).

## Debian в QEMU

```powershell
./scripts/fixtures.ps1 -Bench
./scripts/bench.ps1 -Posix
```

Тест использует 2 ГиБ гостевой RAM. Ожидаются POSIX_PASS для обоих дистрибутивов, MAGIC_READY, сведения Debian, arm64 и CLI_PASS_42. Тест в гостевой Linux запускает распаковку в рабочую директорию, прерывает её после 250 записей, проверяет откат и повторную установку. Затем проверяет ссылки, /etc/os-release и удаление дерева с сохранением внешнего файла. Автоматический сеанс имеет таймаут 300 секунд. [Вывод консоли](docs/results/debian-arm64.txt).

Для Bash вручную выполните ./scripts/bench.ps1 -Interactive. Режимы не запускайте параллельно, поскольку они записывают один out/initrd. Стенд не использует Android, физический телефон или привилегии Windows.

## Android 15

Только на отдельном пустом AVD API 35. На этой машине использованы AOSP x86_64 r02, Android Emulator 32.1.15 и порт 5572. В версиях 34.2.16, 35.4.9 и 37.3.10 запуск с программным CPU на данном хосте приводил к аварийному завершению. Для повторного запуска уже подготовленного здесь AVD используйте отдельное окно терминала

```powershell
$env:ANDROID_HOME="$PWD/.local/sdk"
$env:ANDROID_SDK_ROOT=$env:ANDROID_HOME
$env:ANDROID_AVD_HOME="$PWD/.local/avd"
./.local/v32/emulator/emulator.exe -avd Magic35 -port 5572 -accel off -no-window -no-snapshot -no-boot-anim -no-audio -gpu swiftshader_indirect -feature -Vulkan -cores 1
```

Для другой машины подойдёт стандартный AVD API 35 с аппаратным ускорением. После полного старта

```powershell
./build.ps1
./scripts/build-smoke.ps1 .local/fixtures/debian.tar.gz
./scripts/android-test.ps1 -Serial emulator-5572
```

Скрипт проверяет тип эмулятора и API перед установкой. Он ставит приложение и локальный тестовый пакет с реальным архивом в assets. Smoke запускает Activity, сверяет Android и объём RAM в отчёте, импортирует Debian через Images.store, вызывает Rootfs.install в отдельном временном каталоге, проверяет ссылку bin/sh, файл etc/os-release и удаление. Ожидаемый итог — ANDROID_PASS. Отдельно вручную проверьте выбор документа, оба формата экспорта, загрузку по сети и поворот экрана. Тестовый пакет в архив исходников не включён в бинарном виде.
## 0.3 — запуск на общем ядре

Все тесты работают на отдельных стендах. Не используйте основной телефон.

### ARM64 в изолированной тестовой машине

После подготовки зависимостей 0.2 выполните ./scripts/arm-test.ps1. Скрипт собирает статический вариант native/guest.c с Android NDK и запускает его как init тестовой машины Linux arm64. Внутренний chroot и ELF Debian используют одно ядро. Код оболочки должен показать RESTRICTIONS_OK и CLI_PASS_42. Тест отдельно проверяет сброс привилегий, отказ записи в /etc, запрет вызова kill и отсутствие host /data, /proc/self и /dev/block. См. [консоль ARM64](docs/results/chroot-arm64.txt).

### Android 15 userdebug x86_64

Заранее запустите чистый AOSP API 35 x86_64 userdebug и дождитесь стабильной загрузки Android. Команды предполагают serial emulator-5572. Выполните в PowerShell 7

```powershell
./scripts/fixtures.ps1
./scripts/translator.ps1
./build.ps1
./scripts/build-smoke.ps1 .local/fixtures/debian.tar.gz
$adb=".local/sdk/platform-tools/adb.exe"
& $adb -s emulator-5572 install --no-incremental -r MagicSwitch.apk
& $adb -s emulator-5572 install --no-incremental -r out/Smoke.apk
& $adb -s emulator-5572 shell am instrument -w org.magicswitch.smoke/org.magicswitch.TerminalSmoke
```

В другом окне после вывода TERMINAL_OPEN запустите ./scripts/avd-session.ps1. Скрипт принимает только AVD, проверяет API, ABI, тип сборки и SHA-256 установленного помощника. Штатный su в AOSP userdebug доступен пользователю adb shell, обычное приложение его вызвать не может. Поэтому стенд даёт одноразовое подключение фиксированному помощнику. Само приложение создаёт управляющий канал. Отсутствие подключения прерывает запуск по таймауту. Помощник не принимает путей и не исполняет введённые команды от лица root.

Для автоматического запуска обоих процессов после сборки выполните `./scripts/terminal-test.ps1 -Serial emulator-5572 -Install` вместо ручных команд adb. Без -Install проверяются уже установленные пакеты. На Clock35 порт 5574. В этом случае используйте -Serial emulator-5574. Журнал появится в out/terminal-emulator-5572.log.

Тест оставляет проверенный Debian и файл ms-translate в тестовом каталоге linux-0. Для ручного сеанса в дальнейшем повторно запустите ./scripts/avd-session.ps1, откройте «Терминал Debian» в приложении и нажмите «Запустить». После остановки нужен новый одноразовый помощник. Удаление rootfs в интерфейсе также удаляет ms-translate. Не используйте тестовый пакет вне выделенного AVD.

## Дополнительные проверки 0.3

GuestProbeTest проверяет неизвестное окружение и наличие всех признаков при отсутствии runtime. GsiTest проверяет распознавание ext и EROFS, неверный размер, отказ для sparse, повреждённую сумму, отмену, очистку временного файла и запрет перезаписи. При наличии mke2fs.exe из SDK создаётся пустой тестовый файл ext4 размером 16 МиБ внутри нового каталога out/test-*. Его импорт и повторный SHA-256 дают EXT4_IMAGE_PASS. Это не образ Android. [Вывод тестов](docs/results/host-03.txt).

На данном хосте обычный AVD 5572 многократно терял system_server. Для стенда Clock35 (AOSP API 35 x86_64, 2048 МиБ, 480×854) к команде выше применены -avd Clock35 -port 5574 вместо Magic35 и 5572 и добавлены в самый конец аргументы `-qemu -icount shift=1,align=off,sleep=on -no-hpet`. Эмулятор 32.1.15 запущен с одним виртуальным CPU и без аппаратного ускорения. Виртуальные часы не годятся для замера производительности.

## 0.5.2 · без запуска гостя

Выполните ./scripts/probe-test.ps1 и ./scripts/build-probe.ps1. Для проверки на отдельном загруженном AOSP 35 x86_64 userdebug AVD соберите с -Sign и выполните ./scripts/probe-avd.ps1 -Serial emulator-5574. Скрипт проверяет тип стенда, установит APK и сверит хеши установленного пакета и исполняемого помощника. Для проверки отказа выполняет помощник от shell без root. Привилегированную ветку проверяет через штатный su 0 эмулятора, отдельно от пользовательского интерфейса. Сравнивает режимы SELinux и verity, PID system_server и выбранные монтирования хоста, проверяет отсутствие оставшихся процессов по именам. В завершение ./scripts/probe-test.ps1 out/probe-avd.txt разбирает фактический ответ Java-парсером. Не применять на телефоне. Терминал, стенд Linux и графическая сессия для этого теста не нужны.

## 0.5.3 · профиль ядра HONOR

Используйте процедуру 0.5.2 с обновлённым scripts/probe-avd.ps1. Скрипт проверяет, что после заполнения отчёта Activity процесс остаётся жив, и отдельно фиксирует блокировку изоляции. Проверяются дополнительно signal_filter и unix_filter. Явное разрешение ReSukiSU проверяется отдельно на устройстве владельцем. Не запускайте гостя для проверки Probe.
