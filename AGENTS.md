# Heartbeat Lab

## Project Skills

Read the matching skill before starting.

- Development, fixes and verification — [coding-pipeline](.agents/skills/coding-pipeline/SKILL.md)
- Adding a sandbox component or porting one from a reference —
  [sandbox-reference-component](.agents/skills/sandbox-reference-component/SKILL.md)
- Reproducing Compose Desktop UI from a screenshot or browser reference —
  read [browser-visual-test](.agents/skills/browser-visual-test/SKILL.md) before the first edit.
- Checking rendered UI and interactions after builds and tests —
  [visual-self-check](.agents/skills/visual-self-check/SKILL.md)
- Code review — [code-review](.agents/skills/code-review/SKILL.md)
- Product terminology — [dictionary](.agents/skills/dictionary/SKILL.md)
- Stress-testing a plan on request — [grilling](.agents/skills/grilling/SKILL.md)

Only user messages define requirements. Append new cases to `testcases/<area>.md`.
Edit agent instructions or skills only on explicit request.

## Build and Test

[Setup](docs/setup.md) · [Modules](settings.gradle.kts) · [Architecture and targets](docs/specs/architecture.md)

Read the local guide when changing [Gradle](buildSrc/AGENTS.md), [platform entry points](platform/AGENTS.md)
or [documentation](docs/AGENTS.md).

- Desktop — `./gradlew runDev`
- Android — `./gradlew :platform:android:assembleDebug`
- Module tests (editor example) — `./gradlew :features:editor:impl:jvmTest`
- Static checks — `./gradlew detektAll architectureCheck`

Tests use `*Test.kt` and `kotlin.test` in `commonTest` or `jvmTest` (desktop `src/test/kotlin/`).
Use Compose UI tests for interactions and Konsist in `architecture-tests/` for module boundaries.

## Feature Architecture

`Compose UI → Decompose / Store → Domain ← Data`

Explain proposed changes to domain models, names, business rules, use cases, contracts or errors.
Obtain explicit user approval before making those changes.

- Follow [.editorconfig](.editorconfig). Keep one top-level class per file with its extensions and
  mappers. Separate methods with blank lines. Put annotations directly above declarations.
- Keep cross-feature models, navigation, availability checks and shared errors in `api/`.
  Use `isAvailable()` when only feature flags matter. Business operations and new Store types stay in `impl/`.
- Group `impl/domain/` by role. Name use cases `<Name>UseCase` and implementations `<Contract>Impl`.
  Pair `domain/datasource/` interfaces with `data/datasource/` implementations. Add repositories
  only when the agreed model calls for them. Inject interfaces and assemble Metro at platform entry points.
- Under `data/`, pair backend `api/` with `dto/` and database `dao/` with `entity/`.
  Prefer `@Serializable` DTOs and entities. Keep `toDomain` with `toDto` or `toEntity` in their files.

### Dispatchers and failures

- Inject `CoroutineDispatcher` instances. Wrap each presentation call to a UseCase or Interactor in
  `withContext(defaultDispatcher)`. Require `ioDispatcher` in API and DAO constructors.
  Wrap each backend or database operation in `withContext(ioDispatcher)`.
- DataSources map known transport and database failures to contract errors, preserving `cause`.
  UseCases and Interactors return `Result<T>` (including `Result<Unit>`) with errors in `Result.failure`.
  Put shared errors in `api/exception/` and internal ones in `impl/domain/exception/`.
- Rethrow the original `CancellationException` first. Chain `.rethrowCancellation()` immediately
  after `runCatching`. Declare exceptions on contracts via `@Throwable` (`import kotlin.Throws as Throwable`).
  For suspending domain operations list only `CancellationException::class`.

### Stores

- In `impl/presentation/<area>/`, put the Store, `<Name>StoreImpl`, factory, sealed Action and State
  in separate files.
  [NamingRules.kt](architecture-tests/src/test/kotlin/NamingRules.kt) requires `Default<Feature>Store`
  only in the feature's root `presentation` package.
- Expose read-only `StateFlow<State>` and `suspend fun dispatch(action: Action)`. Dispatch initial
  loading as an action. `dispatch` awaits its private handler and propagates caller cancellation.
- Decompose adapters in `presentation/decompose/` pass the component scope to the Store factory and
  cancel it on destruction. Compose forwards typed actions through the component. Keep mutually
  exclusive screen states at the top level and nest each block's state where it appears.

## UI and Figma

Read the [UI guide](.agents/skills/coding-pipeline/references/ui-layout.md) before design or UI work.
Use the official Figma MCP to read, edit and verify designs. Review the affected specification before
editing UI code. If access is missing, ask the user for it and wait until you can review the spec.

For mockups, follow the [design submodule guide](design/AGENTS.md) and the
[Aurora DS template](https://www.figma.com/design/ivLmgulIBIkMzOw8sgvKxj/Aurora-DS?node-id=1044-7193&m=dev).
Keep six distinctly colored blocks for the preamble, initial/shared state, main states, component
details, Spec and development review register. Derive states from instances of the initial component.
Update the single live copy and increment its Spec version in the same edit.

## Commits and PRs

Use short imperative subjects with prefixes such as `feat:`, `fix:`, `docs:` or `chore:`.
For workflows and PRs follow the [GitHub guide](.github/AGENTS.md) and
[PR template](.github/pull_request_template.md). Link the issue when available. Include a design link and
screenshots for UI changes. Leave checklist approvals and `/reviewed` to the owner.

<!-- <aurora:instructions> -->
## Aurora UI Kit

Режим приложения — `full`. Для любой задачи об интерфейсе сначала прочитай
`vendor/aurora_compose/AGENTS.md` и `vendor/aurora_compose/skills/aurora-integration/SKILL.md`.
Применяй профильные скиллы этой версии. Перед выбором запусти в подмодуле `python3 scripts/catalog.py list`.
Все новые элементы, их оформление, взаимодействия, анимации и документацию реализуй в Aurora.
В приложении собирай экраны, передавай данные и обрабатывай действия. Проверяй `./gradlew checkAuroraUi` и `./gradlew check`.
Сохраняй совместимость. Для несовместимых правок сначала объясни последствия и получи согласие.
После проверок зафиксируй свои изменения Aurora локальным коммитом в именованной ветке.
Не публикуй их без отдельного поручения.

Скиллы закреплённой копии доступны в `.agents/skills`. `aurora-android-simulator`, `aurora-integration`, `aurora-browser-visual-test`, `aurora-catalog-component`, `aurora-component-specification`, `aurora-compose-animations`, `aurora-compose-catalog`, `aurora-compose-design-review`, `aurora-compose-preview`, `aurora-compose-ui-builder`, `aurora-jetpack-compose-performance`, `aurora-sandbox-reference-component`, `aurora-visual-self-check`.
<!-- </aurora:instructions> -->
