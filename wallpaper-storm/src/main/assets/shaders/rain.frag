#version 300 es

precision mediump float;

uniform vec4 uRainColor;
uniform float uBgBrightness;
uniform float uFlashIntensity;
uniform vec3 uFlashColor;

in float vDepth;
in vec2 vTexCoord;
in float vOpacity;

out vec4 fragColor;

// A falling drop is too fast for the eye: all that is seen is a thin, see-through line
void main() {
    // x: -1..1 across the line. y: 0 at the top end, 1 at the bottom end
    float x = vTexCoord.x * 2.0 - 1.0;
    float y = vTexCoord.y;

    // Close lines are out of focus: they fade out gradually from the center to the sides
    float across = 1.0 - x * x;
    across = mix(across, across * across, vDepth);

    // No hard ends, and a longer fade at the end it comes from
    float along = smoothstep(0.0, 0.55, y) * (1.0 - smoothstep(0.80, 1.0, y));

    // Rain barely has a color of its own: it shows the light that reaches it
    vec3 color = uRainColor.rgb * uBgBrightness + uFlashColor * uFlashIntensity * 0.7;

    // Subtle in a dark scene, it stands out when lightning strikes
    float visibility = clamp(mix(0.30, 1.0, clamp(uBgBrightness, 0.0, 1.0)) + uFlashIntensity * 2.0, 0.0, 1.0);

    fragColor = vec4(color, uRainColor.a * vOpacity * across * along * visibility);
}
