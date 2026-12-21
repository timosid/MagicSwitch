# Сначала читать PROGRESS.md и TESTING.md. Не изменять системные разделы, SELinux, службы или блокировку, не выдавать импорт за запуск. Тесты гостей только на отдельном стенде.

Для 0.3 сборка через build.ps1 с Android NDK. Запустите scripts/test.ps1, scripts/arm-test.ps1 и на отдельном AOSP API 35 x86_64 userdebug scripts/terminal-test.ps1. Требования к подготовке в TESTING.md. Не добавляйте debug.jks, .local, out, сторонние бинарники и образы в Git. Изменения native/guest.c требуют повторной сборки и проверки обоих ABI. Профиль Debian нельзя автоматически применять для Android или iOS.
