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

## Start with the product specification

Read the [specification](docs/SPECIFICATION.md), its architecture decisions and
the [affected assessments](docs/VERIFICATION.md) before proposing a change.
Identify applicable rule IDs. Record the intended change in the external
workspace. Update the candidate specification with agreed changes before
implementation. Preserve existing rules when correcting a defect.

Before handoff reconcile each accepted change and decision with the final
specification, code, tests, assessments and [handbooks](docs/README.md).
Keep open decisions explicit. Keep tickets, change proposals, raw journals
and historical reviews outside this checkout. The product must remain
readable and verifiable after those records are removed. Markdown is the
delivery format. Build optional HTML only on request.

## Linking checks to requirements

Follow [Finding a test](docs/VERIFICATION.md#finding-a-test). Put a literal
JUnit Jupiter `@Tag("RULE-01")` on each test method that checks a specified
requirement, replacing the example with the actual ID. Repeat it for each
rule exercised. Leave technical tests without a corresponding rule untagged.
Use standalone `verifies:` comments in other automated checks and `manual:`
markers in manual instructions. Include these files in the documentation
settings. Keep the assessment linked to the exact method or marker. Review
assertions and run results separately from the ID match.
