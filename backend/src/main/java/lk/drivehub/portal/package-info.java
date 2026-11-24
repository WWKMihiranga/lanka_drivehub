/**
 * Portal read models (backend-for-frontend). One snapshot per signed-in area, shaped exactly like
 * the frontend's DemoData so the approved portal screens work unchanged; every snapshot is
 * filtered on the server to what the caller may see. Composes other modules' public APIs only.
 */
@org.springframework.modulith.ApplicationModule(displayName = "Portal")
package lk.drivehub.portal;
