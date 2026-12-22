#version 300 es

precision mediump float;

in vec2 vTexCoord;
uniform sampler2D uTexture;
uniform float uFlashIntensity;
uniform int uIsTextured;
uniform vec4 uLightningColor;
uniform float uGrowthProgress;

out vec4 fragColor;

const float TIP_SOFTNESS = 0.25;

void main() {
    if (uIsTextured == 1) {
        // Soft tip while the bolt grows downwards; fully visible once the growth ends
        float reveal = smoothstep(0.0, TIP_SOFTNESS, uGrowthProgress * (1.0 + TIP_SOFTNESS) - vTexCoord.y);
        if (reveal <= 0.0) {
            discard;
        }
        vec4 texColor = texture(uTexture, vTexCoord);
        if (texColor.a > 0.001) {
            texColor.rgb /= texColor.a;
        }
        fragColor = vec4(texColor.rgb * uLightningColor.rgb, texColor.a * reveal * uFlashIntensity * uLightningColor.a);
    } else {
        fragColor = vec4(uLightningColor.rgb, uFlashIntensity * uLightningColor.a);
    }
}
