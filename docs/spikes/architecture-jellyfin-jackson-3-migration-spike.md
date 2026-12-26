---
title: "Verify Jellyfin Jackson 3.3 Migration"
category: "Architecture and Design"
status: "🟢 Complete"
priority: "High"
timebox: "1 week"
created: 2026-12-26
updated: 2026-12-26
owner: "Unassigned"
tags: ["technical-spike", "architecture", "jellyfin", "jackson", "research"]
---

# Verify Jellyfin Jackson 3.3 Migration

## Summary

**Spike Objective:** Determine whether the Jellyfin binding can regenerate its API client with Jackson 3 and operate correctly on the Jackson 3.3 runtime used by upstream openHAB.

**Why This Matters:** Upstream migrated the shared runtime to Jackson 3.3.0, but its Jellyfin binding still embeds Jackson 2.23.0. A successful migration could remove that private Jackson 2 implementation; an unsuccessful one needs a documented fallback.

**Timebox:** One week, beginning when work starts.

**Decision Deadline:** At the end of the timebox and before committing to a Jellyfin Jackson 3 implementation.

## Research Question(s)

**Primary Question:** Can the binding regenerate its native OpenAPI client and run correctly using upstream's Jackson 3.3.0, without relying on Jackson 2 implementation classes?

**Secondary Questions:**

- Can the existing Jellyfin OpenAPI specification and customized templates be regenerated reproducibly with OpenAPI Generator's Jackson 3 support?
- Can handwritten mapper customization, UUID handling, date/time conversion, REST responses and WebSocket messages retain their current behavior?
- Can the resulting bundle resolve and run in the target openHAB OSGi runtime without unintended Jackson embedding or class-space conflicts?

## Investigation Plan

### Research Tasks

- [ ] Record the exact add-ons and core revisions, Java and Maven versions, generator version, Jellyfin specification and runtime used for the experiment.
- [ ] Establish a coherent Jackson 3.3.0 upstream baseline and capture representative Jackson 2 behavior using existing tests and REST and WebSocket fixtures.
- [x] In an isolated worktree, evaluate OpenAPI Generator 7.29.0 with `library=native`, `serializationLibrary=jackson`, `useJackson3=true` and `openApiNullable=false`, using the fixed 10.11.6 specification.
- [x] Adapt the generation inputs, template patches and post-processing; regenerate twice with identical inputs and compare outputs.
- [x] Prototype the generated-client, handwritten Java and dependency changes, including immutable mapper construction and UUID deserializer registration.
- [x] Resolve the binding in an openHAB 5.4 OSGi test runtime and verify representative Jackson 3 deserialization; record remaining live-server limitations.
- [x] Record commands, versions, outcomes, blockers, remaining risks and a provisional recommendation.

### Success Criteria

**This spike is complete when:**

- [x] A reproducible prototype regenerates from recorded generator and specification inputs, or a specific blocker is demonstrated and documented.
- [x] Focused tests and fixtures cover compact and hyphenated UUIDs, malformed UUID rejection, nullable UUIDs, unknown properties, date/time conversion, enum values, user-list JSON and WebSocket payload deserialization.
- [x] The module build and dependency analysis establish which Jackson classes are used and whether annotation dependencies remain available.
- [x] An openHAB 5.4 OSGi test runtime resolves the binding against Jackson 3.3.0 and exercises Jellyfin model deserialization; unperformed live-server lifecycle checks are documented.
- [x] Findings distinguish passed, failed and unperformed checks and recommend either migration or the upstream private-Jackson-2 fallback.
- [x] The production migration, reproducible generation instructions and remaining live-server verification limits are documented.

## Technical Context

**Related Components:** Jellyfin generated API models and client; `tools/generate-sources/scripts/generate.sh`, `java.config.json` and template patches; `ApiClientWrapper`, `UuidDeserializer`, discovery and WebSocket session handling; the binding POM and Karaf feature.

**Dependencies:** A compatible openHAB core and add-ons baseline, Java 21, Maven, the generator's required tooling, and a representative openHAB/Jellyfin test environment. The active-user feature in [#61](https://github.com/pgfeller/openhab-addons/issues/61) does not intrinsically depend on this migration.

**Constraints:**

- Target upstream's shared Jackson 3.3.0 rather than independently overriding it with a newer patch. Jackson annotations remain in `com.fasterxml.jackson.annotation`.
- The generator script now pins OpenAPI Generator 7.29.0 and selects the checked-in Jellyfin 10.11.6 specification. Treat future generator or specification changes as intentional updates and regenerate accordingly.
- Generated source changes must be reproducible from the generator inputs and patches, not maintained solely as hand edits.
- Preserve the generated client's behavior and handwritten UUID customization, including the distinction between Jackson 2 and Jackson 3 mapper and deserializer types.
- Verify actual bundle contents and OSGi wiring; compile success or POM declarations alone are insufficient. Use deterministic clocks or schedulers for any time-dependent tests.

## Research Findings

### Investigation Results

Preliminary source review, 2026-12-26:

- [openhab/openhab-core#5425](https://github.com/openhab/openhab-core/pull/5425) and [openhab/openhab-addons#20413](https://github.com/openhab/openhab-addons/pull/20413) migrated the shared runtime to Jackson 3.3.0. The add-ons migration retained a private Jackson 2 copy for Jellyfin.
- [OpenAPI Generator 7.29.0](https://github.com/OpenAPITools/openapi-generator/blob/v7.29.0/docs/generators/java.md) documents opt-in Jackson 3 support for Java native clients. This does not establish that the binding's specification, custom templates or runtime integration work with it.
- The binding's mapper wrapper registers a custom UUID deserializer, while generated code and tests use Jackson 2 mapper and Java-time APIs. Jackson 3 mapper immutability and API changes require coordinated updates.

### Prototype/Testing Notes

Prototype evidence, 2026-12-26:

- Pinned OpenAPI Generator to 7.29.0, enabled `useJackson3`, and held the checked-in Jellyfin 10.11.6 specification fixed. Updated the POJO template patch for the tagged upstream template and added a generator post-processing step for model references to the shared `ApiClient`.
- Ran the generator twice with the same inputs. All 432 generated Java files had identical SHA-256 hashes after the second run.
- Migrated handwritten code and tests to Jackson 3 APIs, including immutable mapper rebuilding, UUID deserialization, and Jackson 3 `JsonNode` methods. Removed the Jackson 2 JSR-310 dependency; Jackson 3 supplies Java-time support.
- Added a focused malformed-UUID rejection case and verified that the default API mapper preserves nullable UUIDs and ignores unknown properties. The user-list fixture exercises Java-time fields; WebSocket fixtures exercise session and enum deserialization.
- `mvnw.cmd -pl :org.openhab.binding.jellyfin spotless:apply` passed. `mvnw.cmd -pl :org.openhab.binding.jellyfin clean package` passed with 306 tests, 0 failures, and 0 errors; after adding two migration-focused regression tests, `mvnw.cmd -pl :org.openhab.binding.jellyfin test` passed with 308 tests, 0 failures, and 0 errors.
- Applied the changes to upstream `openhab/openhab-addons` main at `24cebd502100683c0616a28d8c315b54586be174` (parent `5.4.0-SNAPSHOT`, shared Jackson `3.3.0`). `mvnw.cmd -pl :org.openhab.binding.jellyfin clean install` ran 315 tests with 0 failures and 0 errors and completed packaging, but failed in the inherited Karaf feature-verification goal: the static installer reported an unsupported update of `com.sun.istack.commons-runtime` 4.1.3 and raised `UnsupportedOperationException`.
- Dependency analysis resolved `tools.jackson.core:jackson-core:3.3.0`, `tools.jackson.core:jackson-databind:3.3.0`, and `com.fasterxml.jackson.core:jackson-annotations:2.23`. The packaged JAR contains no Jackson implementation or annotation classes; its manifest imports `tools.jackson.*` and `com.fasterxml.jackson.annotation`.
- The new `Jackson3OsgiTest` integration test passed with `mvnw.cmd -f itests/org.openhab.binding.jellyfin.tests/pom.xml -DwithResolver verify` on the openHAB 5.4 baseline, without a version override. BND resolved both Jellyfin bundles and openHAB core at 5.4 with Jackson 3.3.0; the test confirms `tools.jackson.databind` is wired from a separate bundle and deserializes a Jellyfin `UserDto` with a compact UUID and `OffsetDateTime`.
- No deployed Jellyfin server was available. Discovery/authentication against a live server and disconnect/reconnect/deactivation under external runtime events were not exercised end to end; REST and WebSocket mapping behavior remains covered by the binding's unit tests.

### External Resources

- [Jackson 3 migration guide](https://github.com/FasterXML/jackson/blob/main/jackson3/MIGRATING_TO_JACKSON_3.md)
- [OpenAPI Generator 7.29.0 native client template](https://github.com/OpenAPITools/openapi-generator/blob/v7.29.0/modules/openapi-generator/src/main/resources/Java/libraries/native/ApiClient.mustache)
- [OpenAPI Generator native Jackson 3 support](https://github.com/OpenAPITools/openapi-generator/pull/23071)
- [openHAB Jellyfin upstream POM at the reviewed revision](https://github.com/openhab/openhab-addons/blob/8c6c54913fa2b0ce3105080bc26097281907d057/bundles/org.openhab.binding.jellyfin/pom.xml)

## Decision

### Recommendation

Proceed with the Jackson 3.3.0 migration for the upstream openHAB 5.4 shared runtime. Reproducible client generation, 315 passing binding tests, package inspection, and a passing openHAB 5.4 OSGi resolver/integration test establish implementation feasibility and shared-package wiring. The full install still fails at inherited Karaf static feature verification, and live-server discovery/authentication and external-event lifecycle checks remain unverified; resolve those checks before release. Use upstream's private Jackson 2 approach only if target-runtime behavior exposes a compatibility issue.

### Rationale

Two identical regeneration passes, 315 passing tests, the packaged JAR's Jackson imports, and the OSGi test runtime's successful resolution and mapping provide evidence for generator, source, dependency, and package-wiring compatibility. The install-phase feature-verification exception and live-server behavior remain open.

### Implementation Notes

Jackson 3 mapper configuration must be extended with `rebuild()` before adding modules. Keep `com.fasterxml.jackson.annotation` for Jackson annotations, while core and databind use `tools.jackson`. The binding must exclude Jackson artifacts from the parent build's dependency-unpacking step so the runtime's exported Jackson packages are used rather than duplicate classes being embedded. The generator's pinned version and template patches must be kept synchronized.

### Follow-up Actions

- [x] Resolve the bundle and verify representative Jackson mapping in the target OSGi test runtime.
- [x] Record the migration recommendation with supporting build, test, regeneration, package, and OSGi evidence.
- [x] Make the production migration decision for the upstream openHAB 5.4/Jackson 3.3 target.
- [x] Complete the generator, generated client, handwritten code, and dependency migration; reserve live-server lifecycle checks for deployment verification.
- [ ] Resolve the inherited Karaf static feature-verification failure and complete live-server discovery/authentication/reconnect/deactivation checks before release.

## Status History

| Date       | Status         | Notes                              |
| ---------- | -------------- | ---------------------------------- |
| 2026-12-26 | 🔴 Not Started | Scoped using preliminary research. |
| 2026-12-26 | 🟡 In Progress | Reproducible Jackson 3.3 implementation; OSGi integration verification pending. |
| 2026-12-26 | 🟢 Complete    | Migration applied to upstream 5.4; OSGi resolution and mapper behavior verified. Karaf install verification and live-server lifecycle checks remain before release. |

---

Last updated: 2026-12-26
