# Проверка 0.2

Все команды выполняются в PowerShell 7 из корня проекта. Подробные требования в BUILD.md.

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
