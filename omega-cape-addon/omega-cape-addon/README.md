# Omega Cape (Meteor addon, MC 1.21.11, Yarn)

## Setup
1. Clone https://github.com/MeteorDevelopment/meteor-addon-template (1.21.11 branch/tag).
2. Replace its `src/` with this `src/`, delete the template's example module/mixin/json files, and rename the
   package/ids in `build.gradle.kts` / `gradle.properties` if you like.
3. `./gradlew build` -> jar in `build/libs/`, drop into `mods/` with Meteor Client.

## Cape server (needed so other players see your cape)
`python3 server/server.py` on any host (open port 8787, ideally behind HTTPS). Put its URL in the module's
`server-url` setting. Everyone using the addon must use the same server URL.

## Making your own cape
Built-in capes (module setting `cape`): OmegaRed, OmegaBlack, OmegaAnimated, File.

Animated capes: stack the frames vertically in one PNG (each frame 64N x 32N), set cape = File and
`file-frame-ms`. Max 120 frames, 4 MB.

Use `cape-template/cape_template_guide_1024x512.png` to see the layout and paint on
`cape_template_blank_1024x512.png`. Save as PNG into `.minecraft/meteor-client/capes/mycape.png`, then set
cape = File and file-name = mycape.
