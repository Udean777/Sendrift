# Repository instructions for coding agents

These instructions apply to the entire Sendrift repository. Read them before editing. Follow more specific `AGENTS.md` files in a subdirectory when present. The user's current request takes precedence over these conventions when they conflict.

## Project map

- `shared/src/commonMain`: platform-independent Kotlin domain, transfer rules, state, protocols, and coordination.
- `shared/src/{androidMain,iosMain,jvmMain,wasmJsMain}`: implementations that need Android, Apple, JVM, or browser Wasm APIs.
- `composeApp`: shared Compose Multiplatform UI, theme, resources, adaptive shell, and screens across Android, iOS, Desktop, and Web (`/app`).
- `androidApp`, `desktopApp`, `iosApp`: thin platform hosts, packaging, and OS-specific lifecycle/notifications (including iOS Live Activities).
- `webApp`: Astro static public/SEO site and `/app` shell mounting the `:composeApp` Wasm bundle.
- `webSignaling`: TypeScript Cloudflare Worker and Durable Objects.
- `docs/ARCHITECTURE.md`: architecture, module map, protocol flows, and CI overview. Read the relevant sections before changing these areas.

Keep changes focused on the requested behavior. Preserve existing architecture and user changes; do not overwrite unrelated edits or generated files. Do not add a dependency, abstraction, or new layer unless it solves a concrete need. Prefer small, cohesive functions and types with names that describe their purpose. Comments should explain non-obvious constraints or intent, not restate the code.

## Kotlin and Kotlin Multiplatform

- Put logic in the broadest source set where its APIs and behavior are valid. Keep OS APIs, sockets, discovery, and platform storage in the appropriate platform source set behind a clear interface or factory.
- Keep `commonMain` behavior genuinely portable. Do not force platform implementations into identical internals when their runtime behavior must differ; make the shared contract and any differences explicit.
- Prefer regular interfaces and injected implementations for platform boundaries. This project already uses Koin; follow its existing module and initialization patterns rather than introducing a second dependency wiring style.
- Keep domain rules independent of UI and platform frameworks. Preserve the existing domain/data/presentation separation and reuse current protocol and driver abstractions.
- Maintain consistent transfer semantics across platforms: validation, state transitions, timeouts, error outcomes, and protocol compatibility. Update the relevant common and platform tests when behavior or a shared contract changes.
- Use structured concurrency. Tie child work to an owner scope, propagate cancellation, and do not swallow `CancellationException` or report normal cancellation as a transfer failure.
- Prefer immutable values (`val`, immutable collections where practical), narrow visibility, explicit result/state types, and named arguments when same-typed or Boolean arguments would otherwise be unclear.
- Follow Kotlin coding conventions and the repository's `.editorconfig`/ktlint formatting. Keep `@Composable` naming compatible with the configured ktlint exception. Do not silence compiler warnings casually: `shared` treats Kotlin warnings as errors.
- If a class or function grows to handle unrelated responsibilities, extract a cohesive unit only when that improves the call flow and testability. Complexity metrics are review signals, not line-count goals.

## Astro, React, and TypeScript

- Use `.astro` components for static pages and shared site structure. Astro components render HTML without a browser runtime by default; keep public content static unless it needs client interaction.
- Use React islands only for interactive UI. Choose the least eager `client:*` directive that meets the interaction requirement. The transfer workspace currently uses `client:load` because it is the primary interactive app; do not change that without checking startup behavior and user experience.
- Keep browser transfer and signaling logic in Kotlin (`:shared` `wasmJsMain` and `:composeApp` `wasmJsMain`), not duplicated in Astro/TypeScript. Keep `webApp` focused on static SEO pages, PWA/service-worker shell, and the `/app` Wasm mount.
- Treat network messages, URL parameters, browser storage, and other runtime data as untrusted. TypeScript types do not validate runtime input; parse and validate data at the boundary before using it.
- Preserve the existing strict TypeScript settings and Astro checks. Avoid `any`, non-null assertions, and broad casts unless the boundary is understood and the reason is clear. Model optional and failure states explicitly.
- Keep server/build-time values separate from browser-exposed `PUBLIC_*` values. Never put secrets in client code or public environment variables.
- Preserve accessibility, semantic HTML, keyboard behavior, reduced-motion support, and existing SEO metadata when changing UI or pages.

## Protocols, persistence, and security

- Wire formats are cross-platform contracts. Before changing a message, field, state transition, chunking rule, or timeout, inspect all producers/consumers and tests in Kotlin, web app, and signaling code as applicable. Preserve backward compatibility unless the request explicitly authorizes a protocol change.
- Validate identifiers, message kinds, and payload shapes at external boundaries. Keep transfer data peer-to-peer and local-first behavior intact; do not introduce server-side file persistence or upload paths without an explicit product requirement.
- Keep credentials, signing material, local machine configuration, and secrets out of source changes, logs, test fixtures, and documentation. Do not print secret file contents.

## Verification and reporting

- Prefer the narrowest relevant formatter, typecheck, test, or build command for the changed area. The repository-wide `make check` target runs web checks/builds and several Gradle checks; use it when broad validation is appropriate and the task asks for verification.
- Do not claim a check passed unless it was actually run. In the final response, state what changed, what checks ran, and any checks not run or known limitation.
- If a check fails, distinguish an existing/environmental failure from a regression caused by the change.

## Reference guidance

- Kotlin style: <https://kotlinlang.org/docs/coding-conventions.html>
- Kotlin Multiplatform platform APIs: <https://kotlinlang.org/docs/multiplatform/multiplatform-connect-to-apis.html>
- Kotlin Multiplatform structure: <https://kotlinlang.org/docs/multiplatform/multiplatform-project-recommended-structure.html>
- Kotlin coroutine structure and cancellation: <https://kotlinlang.org/docs/coroutines-basics.html>
- Astro islands: <https://docs.astro.build/en/concepts/islands/>
- Astro TypeScript: <https://docs.astro.build/en/guides/typescript/>
- TypeScript strict mode: <https://www.typescriptlang.org/tsconfig/strict.html>
- detekt complexity rules (optional guidance): <https://detekt.dev/docs/rules/complexity/>
