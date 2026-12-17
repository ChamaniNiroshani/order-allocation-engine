# Code quality

[SonarCloud](https://sonarcloud.io/dashboard?id=ChamaniNiroshani_order-allocation-engine) analyses every pull request and
every push to `main`, in the CI job that builds and tests.

## What is analysed

| Part | Analysed for | Coverage |
|---|---|---|
| `src/main`, `pom.xml` | bugs, vulnerabilities, security hotspots, code smells, duplication | yes (JaCoCo) |
| `src/test/java` | the rules for test code | not applicable |
| `frontend/src` (TypeScript) | the same as `src/main` | none: the console has no tests |

- **Coverage** counts every test that `verify` runs, unit and Testcontainers integration tests alike. It is measured on
  the Java code only.
- **Duplication** ignores migrations and seed data (`src/main/resources/db`), tests and the console's mock data.
- **Not analysed:** `load-tests/`, `observability/`, the Dockerfiles and the workflows.

The settings are the `sonar.*` properties in [`pom.xml`](../pom.xml).

## The quality gate

The gate is SonarCloud's default, **Sonar way**. It judges **new code** only, so an old finding does not block an
unrelated change.

| On new code | Required |
|---|---|
| Reliability, security and maintainability rating | A |
| Coverage | at least 80% |
| Duplicated lines | at most 3% |
| Security hotspots reviewed | 100% |

A pull request waits for the result, so a failing gate fails the **Build & test** check. A push to `main` is analysed but
does not wait, so the gate cannot stop the image from being published.

Pull requests from forks and from Dependabot get no `SONAR_TOKEN`. The analysis is skipped there and the build still
passes, so **such a pull request has not been checked by SonarCloud**.

## Reading the results

- **On a pull request:** the `SonarCloud Code Analysis` check links to the findings in the changed code and says which
  gate condition failed.
- **Whole project:** the dashboard linked above. *Overall code* lists everything, *New code* what the gate judges.
- **A finding that is wrong or not worth fixing:** resolve it in SonarCloud as *False positive* or *Accept*, with a
  one-line reason. A security hotspot is marked *Safe* or *Fixed* after review. Do not add suppression annotations for
  whole classes or rules.

## Coverage locally

```bash
./mvnw verify
```

The report is `target/site/jacoco/index.html` (`jacoco.xml` next to it is what SonarCloud reads).
