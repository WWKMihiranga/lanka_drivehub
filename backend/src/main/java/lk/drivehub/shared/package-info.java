/**
 * Cross-cutting building blocks used by every module: configuration, error handling,
 * request tracing and persistence base types. Open module: other modules may use any type here.
 * Keep it free of business logic.
 */
@org.springframework.modulith.ApplicationModule(displayName = "Shared kernel", type = org.springframework.modulith.ApplicationModule.Type.OPEN)
package lk.drivehub.shared;
