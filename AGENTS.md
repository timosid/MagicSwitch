# Сначала читать PROGRESS.md и TESTING.md. Не изменять системные разделы, SELinux, службы или блокировку, не выдавать импорт за запуск. Тесты гостей только на отдельном стенде.

0.5.4 — читайте docs/SESSION.md. Никогда не запускайте session-init-arm64 на телефоне. UID 41001 и корень cgroup принадлежат только одноразовой VM.

Для 0.5 сборка через build.ps1 с Android NDK. Запустите scripts/test.ps1, scripts/arm-test.ps1 и на отдельном AOSP API 35 x86_64 userdebug scripts/terminal-test.ps1. Требования к подготовке в TESTING.md. Не добавляйте debug.jks, .local, out, сторонние бинарники и образы в Git. Изменения native/guest.c требуют повторной сборки и проверки обоих ABI. Для стенда Weston см. docs/WESTON.md. Профиль Debian нельзя автоматически применять для Android или iOS.

После сборки выполните python tests/bundle.py и python scripts/gui-test.py. Для Surface повторите terminal-test.ps1 с -Graphics. Подробности в docs/SURFACE.md.

Для отдельной диагностики 0.5.3 r4 см. TESTING.md и docs/ROOT_PROBE.md. Исполняемый тест дерева процессов отделён от APK. Проверяйте его только на выделенном AVD. Держите JSON телефонов, снимки экрана, ключи подписи и архивы сторонних модулей вне Git. Отчёт и совпадение профиля не предоставляют разрешения на запуск.
