/**
 * Local demo data. Loads the same fictional schools, instructors, vehicles, packages and reviews
 * the frontend demo uses ({@code devdata/demo-catalogue.json}, generated from the frontend's
 * {@code src/lib/seed.ts}). Enabled only by {@code drivehub.seed.enabled=true} (the local profile).
 * Writes with plain JDBC so it depends on no other module's internals.
 */
@org.springframework.modulith.ApplicationModule(displayName = "Demo data (local only)")
package lk.drivehub.devdata;
