# Custom UI lint rules

`:lint-rules` contains a small Android Lint IssueRegistry aligned with the
app's Android Gradle Plugin Lint version. The app loads it through lintChecks;
the ordinary qualityCheck also runs its JVM detector tests.

- **TempoBlankDescription:** reject a statically known empty or whitespace
  Compose Material Icon / Foundation Image description. Decorative imagery can
  explicitly use null; meaningful imagery should use a localized description.
- **TempoHardcodedDesignLabel:** reject statically known letter-containing
  strings directly passed to Material Text or Icon / Foundation Image in the
  new design-system package. Use localized caller parameters or resources.

- **TempoMissingClickRole:** reject omitted and literal-null roles on resolved
  Foundation clickable/combinedClickable calls in the shared design system.

All are error-severity rules. The hardcoded-label and click-role rules are scoped
to shared components until a measured legacy baseline is established. These detectors do not
prove that an icon-only control with a null description has a labelled parent,
or that a control meets touch-size or contrast requirements. Instrumented
semantics tests and further lint rules are needed for those requirements.

Run `./gradlew :lint-rules:test :app:lintDebug :core:designsystem:lintDebug`. Lint API design reference:
https://googlesamples.github.io/android-custom-lint-rules/api-guide.html

## Explicit icon button dimensions

`TempoSmallIconButton` rejects literal size, width and height layout
overrides below 48 dp on resolved Material icon buttons in the shared design
system, including overrides followed by another modifier in a direct chain.
Decorative icon sizes are unaffected. Dynamic values, modifiers passed through
variables or nested arguments, legacy calls and actual hit bounds require
separate checks.
