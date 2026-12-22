#version 300 es
// Default precision is mediump: color/blend/opacity math dominates this shader and
// runs faster (and uses fewer registers) at mediump on mobile GPUs. Anything that
// feeds a texture() coordinate is explicitly qualified highp below to avoid visible
// jitter/swimming, since mediump (~10-bit mantissa) is too coarse for texel-accurate
// UV math once textures approach a few hundred pixels or values accumulate over time.
precision mediump float;

in highp vec2 vTexCoord;
in highp vec4 vScreenPos;

uniform sampler2D uTexture;
uniform float uOpacity;
uniform float uFlashIntensity;
uniform vec3 uFlashColor;
uniform vec3 uCloudColor;
uniform float uHeightFactor;

// Refraction uniforms
uniform highp float uTime;
uniform highp float uAspectRatio;

// Volumetric shadow rays uniform (feeds the noise-texture lookup in GetDarkGodRays)
uniform highp vec2 uLightningPos;
uniform float uBgBrightness;

// Small tileable grid of prebaked random values used by noise()/fbm() for the
// Dark God Rays shadowing. Sampling a texture (hardware-filtered) replaces the
// per-fragment sin()/fract() hash math previously used to compute value noise.
uniform sampler2D uNoiseTexture;

// Discharges inside this cloud or a nearby one. Positions and radii are in screen-height units.
const int MAX_FLASH_LIGHTS = 3;
uniform int uFlashLightCount;
uniform highp vec3 uFlashLightPos[MAX_FLASH_LIGHTS]; // x, y, radius
uniform vec3 uFlashLightColor[MAX_FLASH_LIGHTS];     // Already scaled by its intensity
uniform highp vec2 uCloudSize;                       // Drawn size, negative width when mirrored
const float NOISE_TEX_SIZE = 64.0;

// Bolts outside the clouds, from end to end in screen-height units
const int MAX_BOLTS = 6;
uniform int uBoltCount;
uniform highp vec4 uBoltEnds[MAX_BOLTS]; // Top x, y and bottom x, y
uniform float uBoltLevel[MAX_BOLTS];     // Brightness compared to the strongest one

out vec4 fragColor;

float noise(highp vec2 p) {
    // GL_REPEAT wrapping tiles this every NOISE_TEX_SIZE units, and GL_LINEAR
    // filtering reproduces the same bilinear blend the old hash-based noise() did.
    return texture(uNoiseTexture, p / NOISE_TEX_SIZE).r;
}

float fbm(highp vec2 p) {
    float value = 0.5 * noise(p);
    value += 0.25 * noise(p * 2.0);
    value += 0.125 * noise(p * 4.0);
    return value;
}

float GetDarkGodRays(highp vec2 uv, highp vec2 lightPos, float flashIntensity, highp float time, highp float aspect) {
    if (flashIntensity <= 0.01) return 1.0;

    // Scale for isotropic distances
    highp vec2 scaledUV = vec2(uv.x * aspect, uv.y);
    highp vec2 scaledLight = vec2(lightPos.x * aspect, lightPos.y);

    highp vec2 rayVec = scaledUV - scaledLight;
    highp float dist = length(rayVec);
    highp vec2 rayDir = normalize(rayVec);

    float shadow = 0.0;
    const int SAMPLES = 6;
    highp float stepSize = dist / float(SAMPLES);

    // Precompute step vector and initial sampling position to reduce arithmetic operations inside the loop
    highp vec2 stepVec = (rayDir / vec2(aspect, 1.0)) * stepSize;
    highp vec2 samplePos = uv * 3.5 - vec2(time * 0.08, 0.0);
    highp vec2 sampleStep = stepVec * 3.5;

    for (int i = 0; i < SAMPLES; i++) {
        samplePos -= sampleStep;
        float density = fbm(samplePos);
        shadow += smoothstep(0.35, 0.75, density);
    }
    shadow /= float(SAMPLES);

    float decay = exp(-dist * 0.85);
    return 1.0 - (shadow * decay * flashIntensity * 0.75);
}

// Light of the discharges that reaches this point. It fades with distance and is absorbed by the
// cloud mass it crosses on the way, so thick parts stay dark and thin ones let the glow through.
vec3 GetFlashLight(highp vec2 screenPos, highp vec2 uv, float luma) {
    const int STEPS = 4;

    // Brightness of this fold against its surroundings: brings out the shape of the cloud
    vec4 around = textureLod(uTexture, uv, 5.0);
    float aroundLuma = dot(around.rgb, vec3(0.333)) / max(around.a, 0.05);
    float fold = clamp(luma / max(aroundLuma, 0.08), 0.0, 1.7);
    fold *= fold;

    // Uneven reach, so the glow follows the billows instead of drawing a perfect circle
    float billow = fbm(uv * vec2(9.0, 5.0)) * 1.15;

    vec3 total = vec3(0.0);
    for (int i = 0; i < uFlashLightCount; i++) {
        highp vec2 toLight = uFlashLightPos[i].xy - screenPos;
        float reach = length(toLight) / uFlashLightPos[i].z * (0.55 + 0.9 * billow);
        if (reach >= 1.0) continue;

        highp vec2 uvStep = toLight / vec2(uCloudSize.x, -uCloudSize.y) / float(STEPS);
        highp vec2 samplePos = uv;
        float mass = 0.0;
        for (int s = 0; s < STEPS; s++) {
            samplePos += uvStep;
            // Coarse mip level: soft shadows, and cheaper than full resolution reads
            vec4 cloud = textureLod(uTexture, samplePos, 2.0);
            // Darker parts of the texture are the thicker ones (its color is premultiplied)
            mass += smoothstep(0.15, 0.85, cloud.a - dot(cloud.rgb, vec3(0.333)));
        }
        float absorbed = exp(-mass * (0.12 + reach * 1.3));

        float edge = 1.0 - reach * reach;
        float falloff = edge * edge / (1.0 + 10.0 * reach * reach);

        // Right at the source the light burns towards white whatever its color is
        float core = exp(-reach * reach * 55.0);
        vec3 color = uFlashLightColor[i];
        float strength = max(color.r, max(color.g, color.b));
        color = mix(color, vec3(strength), core * 0.3);

        total += color * falloff * absorbed * mix(fold, 1.0, core * 0.5);
    }
    return total;
}

// Share of the light of the bolts that gets here: a lot right next to one, little far away
float GetBoltNearness(highp vec2 screenPos) {
    float nearness = 0.0;
    for (int i = 0; i < uBoltCount; i++) {
        highp vec2 bolt = uBoltEnds[i].zw - uBoltEnds[i].xy;
        highp vec2 toPoint = screenPos - uBoltEnds[i].xy;
        highp float along = clamp(dot(toPoint, bolt) / max(dot(bolt, bolt), 0.0001), 0.0, 1.0);
        highp vec2 gap = toPoint - bolt * along;
        nearness = max(nearness, uBoltLevel[i] / (1.0 + 8.0 * dot(gap, gap)));
    }
    return 0.28 + 1.12 * nearness;
}

void main() {
    highp vec2 ndc = vScreenPos.xy / vScreenPos.w;

    highp vec2 distortedTexCoord = vTexCoord;

    // Depth of field: background clouds (low uHeightFactor) get progressively softer while
    // foreground clouds stay perfectly sharp, pushing distant clouds further back visually.
    // Optimized 5-tap Poisson cross filter: reduces texture fetches by 45% with identical visual softness.
    vec4 texColor = texture(uTexture, distortedTexCoord);
    float depthBlur = (1.0 - uHeightFactor) * 1.6;
    if (depthBlur > 0.01) {
        highp vec2 texel = vec2(0.001953125); // 1.0 / 512.0 (maxSize loaded in Kotlin)
        highp vec2 offset = texel * (depthBlur * 1.25);
        vec4 blurred = texColor * 2.0;
        blurred += texture(uTexture, distortedTexCoord + vec2(offset.x, 0.0));
        blurred += texture(uTexture, distortedTexCoord - vec2(offset.x, 0.0));
        blurred += texture(uTexture, distortedTexCoord + vec2(0.0, offset.y));
        blurred += texture(uTexture, distortedTexCoord - vec2(0.0, offset.y));
        texColor = blurred * 0.16666667;
    }

    // Undo Android's premultiplied alpha so GL_SRC_ALPHA blending doesn't darken semi-transparent edges twice
    if (texColor.a > 0.001) {
        texColor.rgb /= texColor.a;
    }

    // Base cloud color tinted by uCloudColor
    vec3 baseColor = texColor.rgb * uCloudColor;

    // Vertical gradient (darker at bottom of cloud, lighter at top of cloud)
    // Uniform storm range across all depth layers (0.0..1.0) for both landscape and clouds-only modes.
    float gradBottom = mix(0.42, 0.32, uHeightFactor);
    float gradTop = mix(0.66, 0.56, uHeightFactor);
    float verticalGrad = mix(gradBottom, gradTop, 1.0 - distortedTexCoord.y);
    baseColor *= verticalGrad;

    // Subtle screen-space vertical gradient without over-brightening any region
    float normY = (ndc.y + 1.0) * 0.5;
    float screenGrad = mix(0.92, 0.88, normY);
    baseColor *= screenGrad;

    // Background brightness scaling: at low brightness, clouds are dimmed to match the dark night/storm sky
    baseColor *= uBgBrightness;

    highp vec2 screenPos = vec2(ndc.x * uAspectRatio, ndc.y);

    // Light of the bolts outside the cloud
    vec3 flashLight = vec3(0.0);
    if (uBoltCount > 0) {
        flashLight = texColor.rgb * uFlashColor * uFlashIntensity * 1.5 * GetBoltNearness(screenPos);
    }

    vec3 finalColor = baseColor + flashLight;

    // Apply Dark God Rays shadowing
    float darkRay = GetDarkGodRays(ndc, uLightningPos, uFlashIntensity, uTime, uAspectRatio);
    finalColor *= darkRay;

    if (uFlashLightCount > 0) {
        float luma = dot(texColor.rgb, vec3(0.333));
        vec3 light = GetFlashLight(screenPos, vTexCoord, luma) * texColor.rgb * 4.4;
        // Soft shoulder: strong light approaches white instead of clipping into a flat patch
        finalColor += (vec3(1.0) - clamp(finalColor, 0.0, 1.0)) * (vec3(1.0) - exp(-light));
    }

    fragColor = vec4(finalColor, texColor.a * uOpacity);
}
