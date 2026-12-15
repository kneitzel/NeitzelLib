# NeitzelLib

Read README.md and the affected module's README before changes. Use the declared
Java/Maven baseline and the enclosing workspace's checkout/landing policy.

Prefer Lombok for mechanical getters/setters, constructors and logger declarations
when changing Java code. Use focused annotations that preserve the existing API,
defaults, injection annotations, identity and equality. Keep validation, defensive
copies, JavaFX property operations and lifecycle logic explicit; retain records
and concise interface adapters. `@Data`/`@Value` require an intentional full value
contract, including safe `toString` output. Keep Lombok compile-time-only and
preserve every annotation processor in profile-specific configurations.

Validate affected modules on the JVM and package desktop examples with
`jpackage`. GraalVM Native Image qualification ended on 2026-12-10.

Run affected module tests, including FXML/reflection and generated metadata when
models change. Inspect Surefire XML for test totals and skips.
Do not install changed runtime artifacts over a Designer-pinned baseline without
explicitly qualifying and recording the replacement.

## NChess rights

For chess, chessfx and shared changes affecting them, review third-party rights before
use and against the final diff. Verify source, version, permission for the
intended use, attribution, license texts, provider terms and distribution
obligations. Record evidence or explain why no new rights are involved.
Keep project acknowledgements in English and website credits in German.
Exclude unclear material and track it for review. Third-party services are
optional. Users obtain their own licenses and pay any fees. Preserve offline use.
In the Java workspace follow `.agents/rules/nchess-rights.md` at its root.
