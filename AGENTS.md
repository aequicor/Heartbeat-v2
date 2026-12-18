# Repository Guidelines

## Project Structure

Heartbeat Lab is a Kotlin Multiplatform app with Compose UI. Find Gradle modules in
`settings.gradle.kts`. Features live in `features/<name>/`. Entry points live in `platform/`.
The app shell and navigation live in `shell/` and `navigation/`. Shared services live in `core/`,
SQLDelight migrations in `storage/database/`, and shared Compose assets in
`designsystem/compose/resources/src/commonMain/composeResources/`.

Put shared code in `src/commonMain/kotlin/` and platform code in the matching source set, such as
`src/jvmMain/kotlin/`. Read the directory-specific guides when changing docs, platform entry
points, Gradle, or GitHub workflows. [Docs](docs/AGENTS.md) · [Platform](platform/AGENTS.md) ·
[Gradle](buildSrc/AGENTS.md) · [GitHub](.github/AGENTS.md)

## Build, Run, and Test

Run these commands from the repository root. See the [local setup guide](docs/setup.md) for SDK,
JetBrains Runtime, and Xcode setup.

- `./gradlew runDev` builds and launches the desktop app for the current host.
- `./gradlew :platform:android:assembleDebug` builds the Android debug APK. Use Android Studio to
  launch the app. For iOS, open `platform/ios/Heartbeat.xcodeproj` in Xcode.
- `./gradlew :features:editor:impl:jvmTest` runs the editor implementation's JVM tests.
- `./gradlew detektAll architectureCheck` runs static analysis and architecture checks.

Name tests `*Test.kt`. Use `kotlin.test` in `src/commonTest/kotlin/` for shared logic and
`src/jvmTest/kotlin/` for JVM-specific cases. The desktop app uses `src/test/kotlin/`. Cover changed
behavior, including state transitions, failures, and cancellation where relevant. Use Compose UI
tests for interactions and Konsist tests in `architecture-tests/` for architectural rules.

## Test-Case Workflow

Work is driven by short test cases derived from the user's messages, not by architecture documents. Append cases with an ID and a reference to the source message to `testcases/<area>.md` incrementally; the agent invents no requirements — if input is missing, gently ask the user. Implement against the cases and verify the result by passing them. The business-design pipeline is cancelled for this workflow; read `.agents/skills/heartbeat-testcases/SKILL.md`.

## Kotlin Style

Follow `.editorconfig`. Use four spaces, a 120-character line limit, and one blank line after the
opening brace of a class or interface body. Separate methods from nearby declarations with a blank
line. Place annotations directly above their declarations. Give each top-level class its own
`.kt` file. Keep related extension functions and mappers in that file.

Name new interface implementations by appending `Impl` to the contract name, for example
`AccountDataSourceImpl` for `AccountDataSource`.

## Feature Architecture

Follow the dependency direction `Compose UI → Decompose / Store → Domain ← Data`. The operator
owns the domain model, business rules, use cases, contracts, and errors. Preserve their agreed
names and semantics. Explain any proposed domain change and obtain explicit approval for it.

### Public Contracts, Domain, and Data

- Keep cross-feature models, navigation, availability checks, and recognized errors in
  `api/`. Use a parameterless `isAvailable()` when availability depends only on feature flags.
  Keep Store types and business operations inside the feature implementation.
- Organize `impl/domain/` by role with `model/`, `interactor/`, `usecase/`, `datasource/`,
  and `exception/`. Name use case interfaces `<Name>UseCase` and implementations
  `<Name>UseCaseImpl`. Define narrow DataSource interfaces in `domain/datasource/` and implement
  them in `data/datasource/`. Add a repository only when the agreed domain model calls for one.
  Inject implementations by interface. Assemble the Metro graph at the platform entry point.
- Put backend interfaces in `data/api/`, request and response models in `data/dto/`, database
  interfaces in `data/dao/`, and row models in `data/entity/`. Generally use `@Serializable`
  for DTOs and entities. Define `toDomain` and `toDto` together in each DTO file, and
  `toDomain` and `toEntity` in entity files that require mapping.

### Dispatchers, Errors, and Cancellation

- In presentation, wrap each UseCase or Interactor call in `withContext(defaultDispatcher)`.
  In API and DAO implementations, run each backend or database operation inside
  `withContext(ioDispatcher)`. Inject both dispatchers as `CoroutineDispatcher` through DI.
  Require the IO dispatcher as a constructor parameter.
- Return `Result<T>` from UseCase and Interactor operations, including `Result<Unit>` for
  operations without a value. DataSource implementations map known transport and database errors
  to contract errors and preserve `cause`. Domain operations return those errors with
  `Result.failure`. Keep cross-feature errors in `api/exception/` and internal domain errors in
  `impl/domain/exception/`.
- Rethrow the original `CancellationException` before handling any other failure. Call
  `.rethrowCancellation()` immediately after `runCatching`. Declare exceptions that can
  propagate using `@Throwable` on the contract declaration, with
  `import kotlin.Throws as Throwable`. For suspending domain operations, list only
  `CancellationException::class`.

### Stores, Decompose, and Compose

- Group each UI area under `impl/presentation/<area>/`. Give its Store, implementation, factory,
  sealed Action, and State separate files. Name new Store implementations `<Name>StoreImpl`,
  for example `AccountStoreImpl` for `AccountStore`. Model mutually exclusive screen states
  at the top level and nest state for blocks where it appears.
- Expose read-only `StateFlow<State>` and `suspend fun dispatch(action: Action)`. Keep mutable
  state and handlers private. Dispatch initial loading as an action. Dispatch waits for its
  handler and passes caller cancellation to it.
- Place adapters under `presentation/decompose/`. Decompose chooses how to compose screen areas,
  supplies a component-lifetime scope to the Store factory, and cancels it on destruction.
  Compose renders State and sends typed actions through the component. For example, a button
  model carries a label and a typed action that Compose forwards in `ButtonClicked`.

See the [architecture specification](docs/specs/architecture.md) for module and target rules.
The legacy naming check still requires `Default<Feature>Store` in the root presentation package.
[NamingRules.kt](architecture-tests/src/test/kotlin/NamingRules.kt)

## Figma Specification for UI Changes

Use the official Figma MCP for reading, editing, and verifying designs in this project.

Before changing the UI layer, review the Figma specification for the affected screens or
components. If you lack access to the relevant specification, ask the user to provide it and
wait until you can review it before editing the UI.

## Feature Sign Assembly in Figma

- Use the [Aurora DS feature template](https://www.figma.com/design/ivLmgulIBIkMzOw8sgvKxj/Aurora-DS?node-id=1044-7193&m=dev).
  Keep its six blocks for the preamble, initial and shared screen state, main screen states,
  detailed component states, Spec, and development review register.
- Place each screen's main component in the separate initial and shared screen state block.
  Build each derived state from an instance of that component in the main screen states block.
- Give each block a distinct color within the feature sign.
- Keep a single live copy of the mockups. For every change, edit that copy in place and
  automatically increment the version in the Spec block as part of the same update.

## Commits and Pull Requests

Use short, imperative subjects with prefixes such as `feat:`, `fix:`, `docs:`, and `chore:`.
Use the repository PR template. Link the issue when available, summarize the agreed scope, and
record verification commands, results, and CI links. For UI changes, link the design and
include screenshots. Update the per-commit owner review checklist with the current HEAD SHA.
[PR template](.github/pull_request_template.md)

## UI Layout and Motion

Before starting any task involving UI design, layout, visual refinement, responsive behavior, typography, component styling, interaction states, or animation, read `skills/ui-layout/SKILL.md` and apply it to the affected screens and components. This includes requests to implement a Figma design, improve an existing Compose UI, or fix visual and interaction defects.

For implementation tasks, deliver the requested UI changes in the application source files. Edit agent instructions or skills only when the user explicitly requests configuration changes. Preserve the repository's Figma review requirements and the user's file scope.
