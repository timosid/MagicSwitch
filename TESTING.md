## 0.6.5

scripts/test.ps1 включает ReturnPolicyTest. На ALI-NX1 получены EACCES для GET_LEASE и ATOMIC TEST_ONLY. По разрешению владельца проверены запуск из APK, слой MagicSwitch-XFCE в HWC Device/Device, выбор Home через adb shell input tap, два события Weston, ответы HTTP и HTTPS 200. Ручной выход и отдельный 45-секундный запуск вернули Launcher. Проверены исчезновение слоя и завершение weston, Xwayland, xfdesktop и процесса Python. SYSTEM_ALERT_WINDOW возвращён в default, SELinux Enforcing. SHA-256 установленного base.apk совпал с локальной сборкой. Физический палец, жесты несколькими пальцами, перегрев, остановка из уведомления и остановка при блокировке отдельно на телефоне не проверялись. Не имитируйте перегрев и зависания на основном устройстве.

## 0.6.4

На ARM64-стенде последовательно запустить scripts/gui-test.py без параметров, затем с --wide, затем с --kms. Все используют общие временные файлы. Для KMS требуются KMS_READY virtio_gpu, четыре KMS_FRAME_PASS и GUI_PASS. Для каждого кадра проверяется RGB центральной области через QMP. Наблюдалось изменение пикселей текста от 0 до 67. Сборка и хеш модулей описаны в BUILD.md. Не переносить тестовый init на телефон.

На ALI-NX1 с отдельным разрешением пользователя подтверждены ограничения KMS и альтернативная цепочка из docs/DISPLAY064.md. При запуске из APK наблюдались Adreno (TM) 710, HWC Device/Device для SurfaceView, ответы 200 в /tmp/https-test и /tmp/socks-test гостя, различные ns/net для Weston и PID 1. Проверены Home, сворачивание и возврат панели, касание значка Home в XFCE и завершение процессов. SELinux Enforcing. SYSTEM_ALERT_WINDOW возвращён в default. Не проверены все приложения, долговременная нагрузка и автономная передача управления панелью телефона.

## 0.6.3

scripts/test.ps1 включает EndpointTest. На ALI-NX1 с временным su и отдельным разрешением пользователя проверены обновление APK, «Окно + HTTPS», HTTP 200 в /tmp/https-test внутри гостя, различные ссылки ns/net хоста и Weston, пустая таблица IPv4 route, CapEff 0, NoNewPrivs 1, Seccomp 2 и SELinux Enforcing. После Home на экране оставался XFCE, показания дошли до кадра 96 и события 2. После «Стоп» Weston, Xwayland, xfdesktop и Python завершились. Разрешение возвращено в default. В автономном режиме повторно получены кадры XFCE без TCP-слушателя. Остановка выключением дисплея, длительные нагрузки, браузеры и VPN отдельно не проверены. JSON и снимки остаются вне Git.

## 0.6.2

После scripts/build-local.ps1 и build.ps1 выполнить python scripts/gui-test.py и затем python scripts/gui-test.py --wide. Оба используют один initrd последовательно. Требуются четыре события и изменение текста. В широком тесте применён out/desktop.so в минимальном Weston, без XFCE.

# Тестирование

0.6.1. Проверка Local через python tests/local_apk.py out/local-unsigned.apk. Ручная проверка XFCE на выделенном ARM64 по docs/XFCE061.md. Не путать с отдельным графическим тестом 480×320.

0.6.0. ./scripts/arm-test.ps1 -Admin проверяет отдельный профиль QEMU без сети. Обычный ./scripts/arm-test.ps1 выполняйте последовательно, они используют один initramfs. Тест телефона не автоматизирован. См. docs/ADMIN060.md.

0.5.9. python tests/local_apk.py out/local-unsigned.apk проверяет ABI, каталог и комплект поставки. Ручной тест и ограничения в docs/LOCAL059.md. Разрешение владельца на тест 0.5.9 не переносится на будущие запуски.

0.5.8. На выделенном Android-стенде с установленным APK запустите python scripts/gui-test.py --panel. Условия в docs/HONOR058.md. Разовое разрешение на CLI не распространяется на новые испытания телефона.

0.5.7. После сборки выполните python scripts/gui-test.py --ramfb --apk out/MagicSwitch-SessionLab-0.5.7.apk. Ожидаются четыре RAMFB_MATCH и GUI_PASS. См. docs/RAMFB.md.

0.5.6. ./scripts/session-test.ps1 -Apk out/MagicSwitch-SessionLab-0.5.6.apk после сборки. Ожидаются 4 + 11 + 4 SESSION_PASS, три SESSION_BENCH_PASS. Для гибридного режима нужен Bookworm по docs/SESSION.md.

0.5.5. В PowerShell выполните ./scripts/build-session.ps1 -Sign и ./scripts/session-test.ps1 -Apk out/MagicSwitch-SessionLab-0.5.5.apk. Ожидаются 11 + 4 SESSION_PASS и два SESSION_BENCH_PASS. Сообщение ядра об OOM для dash ожидается только внутри VM. scripts/probe-test.ps1 проверяет также отказы временного root.

Для 0.5.4 запустите ./scripts/session-test.ps1 -Apk out/session-unsigned.apk после сборки. Пять сценариев и ограничения описаны в [SESSION](docs/SESSION.md).

Все команды выполняются в PowerShell 7 из корня проекта. Подробные требования в [BUILD.md](BUILD.md).

## 0.5.3 r4 · Root Probe без гостя

Для диагностики нужны JDK 17, Android SDK 35, NDK и Python. Сценарий с -BuildOnly компилирует отдельный тест без вызова ADB. Для сравнения с подписанным APK см. инструкции сборки.

```powershell
./scripts/probe-test.ps1
./scripts/build-probe.ps1
./scripts/supervision-test.ps1 -BuildOnly
```

Для отдельного загруженного AOSP 35 x86_64 userdebug AVD с SELinux Enforcing и shell UID 2000 используйте подписанный APK r4. Вызов probe-avd устанавливает пакет и сверяет хеши APK и ELF, ждёт завершения предварительной проверки в Activity без запроса root, проверяет код отказа 77 без su и запускает тот же помощник через штатный su 0 эмулятора. Проверяются 10 основных результатов, ещё два результата PID и IPC фиксируются отдельно. Дополнительно обязательны 6 результатов наблюдения за собственным процессом. Проверяются PID system_server, режимы SELinux и verity, выбранные монтирования и отсутствие процессов по именам. Параметры загрузки при разборе ответа AVD в Java имитируются только внутри теста.

```powershell
./scripts/probe-avd.ps1 -Serial emulator-5574
./scripts/probe-test.ps1 -Report out/probe-avd.txt
./scripts/supervision-test.ps1 -Serial emulator-5574
python tests/probe_dialog.py --serial emulator-5574
```

[Вывод Probe](docs/results/probe-053r4-avd.txt) · [Проверка дерева и отказов](docs/SUPERVISION.md). Не запускайте эти сценарии на телефоне. Оба теста работают без гостя. Временный файл проверки дерева удаляется со стенда после завершения.

Последняя команда отдельно проверяет [отмену, отказ в su и холодный старт](docs/results/probe-dialog-053r4-x86_64.txt). Она требует adb в PATH, выделенный Clock35 со стандартным AOSP userdebug без менеджера root и опубликованный APK r4 на переднем плане. Тест сверяет SHA-256 установленного пакета, выбирает кнопки по имени пакета и подписи, останавливает только процесс Probe и заново открывает его. При другом окне или системном диалоге тест прерывается. В процессе разработки на этом медленном AVD встречалось предупреждение System UI об отсутствии ответа.

После r4 сценарий supervision-test компилируется с NDK для обеих ABI на Windows или Linux x86_64. Укажите -Repeat 5 для пяти серий. В каждой серии десять сценариев. LIMIT_CONFIRMED означает воспроизведённую потерю контроля над двумя потомками до вмешательства внешнего стенда. Последняя строка HARNESS_CLEAN проверяет остаток дочерних процессов и число дескрипторов. FIXED_WORKERS применим только к трём заранее созданным процессам.

Для отдельного загруженного userdebug AVD API 35 с собственной ABI arm64-v8a (не x86 с транслятором) и штатным su 0 укажите фактический порт эмулятора. При несовпадении ABI проверка остановится до установки или отправки исполняемого файла.

```powershell
./scripts/supervision-test.ps1 -Serial emulator-5580 -Abi arm64-v8a -Repeat 5
./scripts/probe-avd.ps1 -Serial emulator-5580 -Abi arm64-v8a
./scripts/probe-test.ps1 -Report out/probe-avd-arm64.txt
```

Для ручного запуска на чистом Linux-стенде предназначен [ARM64 AVD diagnostics](.github/workflows/arm-avd.yml). Используются опубликованный APK r4, AOSP API 35 ARM64 r02 и эмулятор 37.3.10 с проверкой SHA-256. Режим программной эмуляции AArch64 на x86_64 экспериментальный. Тест требует пустого списка ADB, наблюдает за созданным AVD и не публикует его необработанный журнал. Публичный сценарий не использует ключи подписи. Обычная проверка на push только компилирует тест обоих ABI.

### Ограничения ресурсов

На том же выделенном AVD выполните `./scripts/supervision-test.ps1 -Serial emulator-5574 -Resources -Repeat 3`. Для ARM64 укажите порт своего стенда и добавьте `-Abi arm64-v8a`. Без ADB обе архитектуры компилирует `./scripts/supervision-test.ps1 -BuildOnly -Resources`.

[Протокол x86_64](docs/results/resources-x86_64.txt) фиксирует четыре проверки. Каждый потомок снижает только собственные лимиты. Два файла memfd ограничены по восемь байт каждый. Канал, открытый до снижения NOFILE, остаётся рабочим. Нулевой NPROC запрещает fork непривилегированному процессу. При ограничении AS отклоняется отображение одной страницы. Проверены неизменность лимитов родителя, успешный новый fork и отсутствие оставшихся потомков. Это не проверка квоты /home, общего потребления памяти или отдельного гостевого UID. [Семантика лимитов Linux](https://man7.org/linux/man-pages/man2/getrlimit.2.html).

### Локальный ARM64 AVD на Windows x86_64

Понадобятся SDK platform-tools, emulator 37.3.10 и system-images/android-35/default/arm64-v8a r02. Задайте ANDROID_HOME или используйте .local/sdk. Подготовьте APK по [BUILD.md](BUILD.md) и положите в out. Укажите полный путь к adb, если его нет в PATH. Команда с -CheckOnly не создаёт AVD. Основной сценарий создаёт выделенный профиль ArmApi35 в .local/avd, отказывается менять чужую конфигурацию и запускает только эмулятор. Сырые журналы остаются в out.

```powershell
./scripts/start-arm-avd.ps1 -CheckOnly
./scripts/start-arm-avd.ps1
adb -s emulator-5578 emu avd name
adb -s emulator-5578 shell getprop sys.boot_completed
```

Дождитесь имени ArmApi35 и свойства 1. Доступность ADB сама по себе не означает окончания загрузки. Убедитесь, что проверки завершаются без смены PID system_server, затем закройте только этот экземпляр.

```powershell
./scripts/supervision-test.ps1 -Serial emulator-5578 -Abi arm64-v8a -Repeat 5
./scripts/probe-avd.ps1 -Serial emulator-5578 -Abi arm64-v8a
./scripts/probe-test.ps1 -Report out/probe-avd-arm64.txt
if ((adb -s emulator-5578 emu avd name)[0].Trim() -ceq "ArmApi35") {
    adb -s emulator-5578 emu kill
}
```

Обычная программа emulator.exe на этом Windows x86_64 отказалась создавать AVD чужой архитектуры. Использован входящий в SDK qemu-system-aarch64-headless с программным CPU и виртуальной платой virt. Без -singlestep в Windows и Linux наблюдалось завершение lmkd до готовности Android, до установки APK. При переводе по одной инструкции эта стадия пройдена. Причину на уровне эмулятора не установили. Замеры производительности на таком стенде неприменимы к смартфону.

Для локальной проверки экспортированного JSON поместите его в out и укажите имя в команде ниже. Поддерживаются строки отчётов 0.5.3 r2, r3 и r4, размер не более 16 КиБ. Дубликаты ключей, вложенные объекты и управляющие символы отклоняются. Офлайн-тест проверяет согласованность полей с правилами отчёта. Подлинность JSON он не устанавливает. Доступ к устройству для разбора не нужен.

```powershell
./scripts/probe-test.ps1 -ExportJson ./out/MagicSwitch-Probe.json
```

## Отдельная полная сборка 0.5

Для 0.5 выполните также [инструкции для Surface и XFCE](docs/SURFACE.md). Все Android-тесты гостей предназначены исключительно для отдельного AVD.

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
