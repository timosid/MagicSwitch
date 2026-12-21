# Weston 14 на Debian ARM64

Выполнено в отдельной QEMU virt без блочных устройств, сетевого адаптера и общих каталогов. В initramfs есть внешние утилиты и два архива. Минимальный init распаковывает Debian и выбранные файлы пакетов в /guest. Вызов chroot --userspec=10148:10148 /guest запускает тест с непривилегированным UID. Внутри создаются закрытый XDG_RUNTIME_DIR, собственный Wayland-сокет, compositor Weston с kiosk-shell и клиент weston-simple-shm. Для рендера выбран Pixman на CPU, выход headless 480×320. В госте нет DRM и доступа к Android.

Снимки запрашивает weston-screenshooter. Режим --debug даёт клиентам расширенный доступ к композитору, поэтому он ограничен одноразовым стендом с доверенным содержимым. Профиль Android CLI не меняется и по-прежнему не разрешает создание сокетов. Этот сценарий относится к 0.4. Для графического APK 0.5 используется [отдельный модуль](SURFACE.md) без --debug.

## Повторение на Windows

Нужны локальные зависимости стенда из [BUILD.md](../BUILD.md), tar.exe с поддержкой deb и xz, Python 3 и Pillow. Из корня проекта выполните

```powershell
./scripts/fixtures.ps1 -Bench
python -m pip install Pillow
python scripts/weston.py
```

Скрипт сверяет закреплённые SHA-256 Debian и ядра. scripts/weston-pack.py скачивает из [Debian](https://deb.debian.org/debian/) пакеты согласно [списку путей и SHA-256](../scripts/weston.lock), проверяет каждый пакет до чтения и собирает tar без установки на хосте. Список составлен по main/binary-arm64/Packages.xz trixie с SHA-256 5b9a010e6730e4019e90fcb81c92ad59f061955890d691b7d111637d3f8d3dab. Это подмножество для теста, без установки dpkg и maintainer scripts. При обновлении зеркала старые файлы могут исчезнуть. Кэш лежит в .local/weston. Не распространяйте сформированный initrd или пакеты без проверки лицензий и обязательств каждого компонента. [Исходники Weston в Debian](https://sources.debian.org/src/weston/14.0.2-1/).

Проверка ждёт два PNG через последовательный порт и сверяет размер, число цветов и различие декодированных RGB. Лимит времени работы виртуальной машины 180 секунд. Результат WESTON_FRAMES_PASS. Значения хешей разных запусков меняются с фазой анимации.

[Журнал](results/weston-04.txt) · [Кадр 1](results/weston-1.png) · [Кадр 2](results/weston-2.png)
