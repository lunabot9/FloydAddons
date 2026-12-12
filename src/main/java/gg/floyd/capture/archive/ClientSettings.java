package gg.floyd.capture.archive;

/** Client options relevant to mouse-to-rotation mapping and view; equality drives SETTINGS change records. */
public record ClientSettings(double sensitivity, boolean rawMouseInput, boolean smoothCamera, int fov, int guiScale,
                             boolean autoJump, int renderDistance, boolean invertMouseX, boolean invertMouseY,
                             boolean toggleCrouch, boolean toggleSprint, double fovEffectScale, int framerateLimit,
                             boolean enableVsync, int windowWidth, int windowHeight) {
    public Json toJson() {
        return new Json()
            .put("sensitivity", sensitivity)
            .put("rawMouseInput", rawMouseInput)
            .put("smoothCamera", smoothCamera)
            .put("fov", fov)
            .put("guiScale", guiScale)
            .put("autoJump", autoJump)
            .put("renderDistance", renderDistance)
            .put("invertMouseX", invertMouseX)
            .put("invertMouseY", invertMouseY)
            .put("toggleCrouch", toggleCrouch)
            .put("toggleSprint", toggleSprint)
            .put("fovEffectScale", fovEffectScale)
            .put("framerateLimit", framerateLimit)
            .put("enableVsync", enableVsync)
            .put("windowWidth", windowWidth)
            .put("windowHeight", windowHeight);
    }
}
