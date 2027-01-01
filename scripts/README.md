# Координация сессий Codex в Heartbeat

На Windows x64 с Python 3.11+ из корня проекта выполните
`python -B scripts/coord.py setup`. Нужен подмодуль `vendor/aurora_compose`.
Установщик использует его версии Agent Mail и Compose Preview. Локальные параметры
MCP и хуки находятся в `.codex/config.toml`, данные и ключ Agent Mail — в
`.gradle/aurora-coord`. Оба пути исключены из Git.

В новой сессии Codex проверьте в `/hooks` команду `scripts/coord.py hook`
для SessionStart, PreToolUse и Stop. После подтверждения откройте новую сессию
и проверьте `/mcp`. Для Android Studio нужен включённый MCP Server на порту 64342.

- `python -B scripts/coord.py status` показывает резервы и очередь HB-v2.
- `python -B scripts/coord.py claim путь` резервирует файл перед записью из оболочки.
  Для apply_patch резерв создаёт хук. `python -B scripts/coord.py release`
  освобождает файлы текущей сессии. Это также делает Stop.
- `python -B scripts/coord.py gradle :features:editor:impl:jvmTest` запускает
  задачу HB-v2 через очередь. Для запуска приложения используйте задачу `runDev`.

Compose Preview работает из корня HB-v2. Compose Hot Reload управляет песочницей
Aurora. Команды `prepare-hot`, `ui-acquire`, `ui-release` и `gradle runAurora`
используют её очередь. Освобождайте управление через `ui-release` после каждого
сценария. Для правок внутри подмодуля отдельно резервируйте файлы из его корня
по [инструкции Aurora](../vendor/aurora_compose/scripts/coord.md).
