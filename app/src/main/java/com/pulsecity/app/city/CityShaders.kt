package com.pulsecity.app.city

internal object CityShaders {
    val screenVertex = """
        #version 300 es
        out vec2 vUv;
        void main() {
            vUv = vec2(float((gl_VertexID << 1) & 2), float(gl_VertexID & 2));
            gl_Position = vec4(vUv * 2.0 - 1.0, 0.0, 1.0);
        }
    """.trimIndent()

    val skyFragment = """
        #version 300 es
        precision highp float;
        uniform float uMood;
        uniform float uTime;
        uniform float uAspect;
        uniform float uHorizon;
        in vec2 vUv;
        out vec4 frag;

        float hash(vec2 p) {
            return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453);
        }
        float noise(vec2 p) {
            vec2 a = floor(p);
            vec2 f = fract(p);
            f = f * f * (3.0 - 2.0 * f);
            return mix(mix(hash(a), hash(a + vec2(1,0)), f.x),
                mix(hash(a + vec2(0,1)), hash(a + vec2(1,1)), f.x), f.y);
        }
        void main() {
            vec3 zenith = vec3(.045, .069, .125);
            vec3 horizon = vec3(.23, .37, .48);
            vec3 light = vec3(.35, .60, .71);
            float sun = 1.0;
            if (uMood == 1.0) {
                zenith = vec3(.027, .068, .104);
                horizon = vec3(.22, .31, .39);
                light = vec3(.18, .31, .44);
                sun = .08;
            } else if (uMood == 2.0) {
                zenith = vec3(.101, .076, .153);
                horizon = vec3(.66, .33, .33);
                light = vec3(.98, .65, .37);
            } else if (uMood == 3.0) {
                zenith = vec3(.031, .018, .083);
                horizon = vec3(.30, .20, .49);
                light = vec3(.63, .42, 1.0);
                sun = .34;
            } else if (uMood == 4.0) {
                zenith = vec3(.022, .034, .077);
                horizon = vec3(.13, .22, .35);
                light = vec3(.45, .57, .79);
                sun = .25;
            }
            float sky = smoothstep(uHorizon - .16, 1.0, vUv.y);
            vec3 color = mix(horizon, zenith, sky);
            vec2 p = vec2((vUv.x - .73) * uAspect, vUv.y - max(.76, uHorizon + .04));
            float distanceToLight = length(p);
            color += light * exp(-distanceToLight * 7.9) * (.62 * sun);
            float disk = (1.0 - smoothstep(.045, .047, distanceToLight)) * sun;
            color = mix(color, light * 1.20, disk * .58);
            if (uMood == 1.0) {
                vec2 drift = vec2(vUv.x * 7.6 + uTime * .04, vUv.y * 19.0);
                float clouds = noise(drift) * .76 + noise(drift * 2.6) * .24;
                color *= .57 + .48 * smoothstep(.15, .91, clouds);
            } else {
                vec2 starUv = vec2(vUv.x * uAspect, vUv.y) * 180.0;
                float star = step(.991, hash(floor(starUv))) * (1.0 - smoothstep(.06, .30, length(fract(starUv) - .5)));
                color += vec3(.32, .33, .51) * star * smoothstep(.60, .95, vUv.y) * (uMood >= 3.0 ? 1.0 : .38);
            }
            color += (hash(gl_FragCoord.xy) - .5) * .009;
            frag = vec4(color, 1.0);
        }
    """.trimIndent()

    val cityVertex = """
        #version 300 es
        precision highp float;
        layout(location=0) in vec3 aPosition;
        layout(location=1) in vec3 aNormal;
        layout(location=2) in vec4 aPlace;
        layout(location=3) in vec4 aScale;
        layout(location=4) in vec4 aTint;
        uniform mat4 uProjection;
        uniform float uTime;
        out vec3 vLocal;
        out vec3 vWorld;
        out vec3 vNormal;
        flat out vec3 vScale;
        flat out vec3 vColor;
        flat out float vSeed;
        flat out float vMaterial;
        flat out float vRisk;
        void main() {
            vec3 world = aPosition * aScale.xyz + aPlace.xyz;
            world.x += aTint.w * smoothstep(.2, 6.0, world.y) * sin(uTime * 9.5 + aScale.w * 54.0) * .082;
            world.z += aTint.w * smoothstep(.2, 6.0, world.y) * sin(uTime * 7.7 + aScale.w * 71.0) * .055;
            vLocal = aPosition + vec3(.5);
            vWorld = world;
            vNormal = normalize(aNormal / max(aScale.xyz, vec3(.02)));
            vScale = aScale.xyz;
            vColor = aTint.xyz;
            vSeed = aScale.w;
            vMaterial = aPlace.w;
            vRisk = aTint.w;
            gl_Position = uProjection * vec4(world, 1.0);
        }
    """.trimIndent()

    val cityFragment = """
        #version 300 es
        precision highp float;
        uniform vec3 uEye;
        uniform float uMood;
        uniform float uTime;
        in vec3 vLocal;
        in vec3 vWorld;
        in vec3 vNormal;
        flat in vec3 vScale;
        flat in vec3 vColor;
        flat in float vSeed;
        flat in float vMaterial;
        flat in float vRisk;
        out vec4 frag;

        float hash(vec2 p) {
            return fract(sin(dot(p, vec2(17.127, 91.713))) * 43758.5453);
        }
        float stroke(float distance, float width) {
            return 1.0 - smoothstep(width, width + fwidth(distance), distance);
        }
        void main() {
            vec3 n = normalize(vNormal);
            vec3 light = normalize(vec3(-.59, .79, .42));
            float direct = max(0.0, dot(n, light));
            float lighting = .64 + .43 * direct + .14 * max(0.0, n.y);
            vec3 tint = uMood == 2.0 ? vec3(1.18, .96, .91) : vec3(.92, 1.04, 1.12);
            vec3 color = vColor * lighting * tint;
            if (vMaterial == 1.0) {
                vec3 shell = vec3(.10, .145, .215) + vColor * (.245 + vSeed * .10);
                color = shell * lighting * tint;
                if (abs(n.y) < .72) {
                    float h = abs(n.x) > abs(n.z) ? vLocal.z : vLocal.x;
                    float sideLength = abs(n.x) > abs(n.z) ? vScale.z : vScale.x;
                    vec2 tiles = vec2(h * max(2.0, floor(sideLength * 2.75)),
                        vLocal.y * max(2.0, floor(vScale.y * 3.28)));
                    vec2 pane = abs(fract(tiles) - vec2(.5));
                    float frames = stroke(pane.x, .323) * stroke(pane.y, .255);
                    float lit = step(.28, hash(floor(tiles) + vec2(vSeed * 59.0, n.x * 3.1 + n.z * 6.8)));
                    float detail = 1.0 - smoothstep(.32, 1.05, length(fwidth(tiles)));
                    color = mix(color, color * .60 + vColor * (.10 + lit * .90), frames * detail);
                    float edge = stroke(min(h, 1.0 - h), .042);
                    color += vColor * edge * (.15 + .17 * direct);
                    if (vRisk > .0) {
                        float zig = .38 + .31 * (vLocal.y - .5) + .07 * sin(vLocal.y * 31.0 + vSeed * 8.0);
                        float crack = stroke(abs(h - zig), .014);
                        color = mix(color, color * .23 + vec3(.29, .055, .11), crack * .87);
                    }
                } else if (n.y > .0) {
                    float mid = max(abs(vLocal.x - .5), abs(vLocal.z - .5));
                    color += vColor * (stroke(abs(mid - .36), .016) * .33 + .13);
                }
            } else if (vMaterial == 2.0) {
                color = vColor * (.66 + .38 * direct);
            } else if (vMaterial == 5.0 && n.y < .65) {
                color += vec3(.02, .044, .057) * stroke(abs(vLocal.y - .13), .036);
            } else if (vMaterial == 6.0) {
                vec3 line = vWorld;
                vec2 f = abs(fract(line.xz / 2.5) - .5);
                float grid = (stroke(f.x, .013) + stroke(f.y, .013)) *
                    (1.0 - smoothstep(44.0, 94.0, length(line.xz)));
                float waves = sin(vWorld.z * 3.9 + sin(vWorld.x * 1.73 + uTime * .4) * .88 - uTime * .87);
                float reflection = exp(-pow((vWorld.x - 13.0) * .064, 2.0)) * (waves * .5 + .5);
                color += vec3(.043, .105, .155) * grid * .65 + vec3(.009, .043, .062) * reflection * .40;
                if (uMood == 2.0) color += vec3(.074, .025, .041) * reflection;
                if (uMood == 3.0) color += vec3(.037, .011, .111) * reflection;
            }
            vec3 fog = uMood == 2.0 ? vec3(.32,.18,.25) : vec3(.09,.15,.23);
            float distanceToEye = length(uEye - vWorld);
            float distanceFog = smoothstep(28.0, 125.0, distanceToEye);
            if (vMaterial == 6.0) fog = mix(fog, vec3(.083,.137,.19), .55);
            color = mix(color, fog, distanceFog * (uMood == 1.0 ? .82 : .62));
            float alpha = vMaterial == 6.0 ? 1.0 - smoothstep(80.0, 143.0, distanceToEye) : 1.0;
            frag = vec4(color, alpha);
        }
    """.trimIndent()

    val sparksVertex = """
        #version 300 es
        precision highp float;
        layout(location=0) in vec4 aSpark;
        layout(location=1) in vec3 aTint;
        layout(location=2) in vec2 aSpreadAndFlare;
        uniform mat4 uProjection;
        uniform float uTime;
        uniform float uPointScale;
        out vec3 vTint;
        out float vAlpha;
        out float vFlare;
        void main() {
            float seed = aSpark.w;
            float phase = fract(uTime * .55 + seed * 9.0);
            vec3 world = aSpark.xyz;
            vFlare = aSpreadAndFlare.y;
            if (vFlare > .5) {
                phase = fract(uTime * .20 + seed);
                vAlpha = (1.0 - smoothstep(.0, .31, phase)) * .96;
                gl_Position = uProjection * vec4(world, 1.0);
                gl_PointSize = clamp(uPointScale * (23.0 + phase * 120.0) / gl_Position.w, 8.0, 72.0);
            } else {
                float angle = seed * 22.0 + phase * .9;
                world.xz += vec2(cos(angle), sin(angle)) * aSpreadAndFlare.x * (.13 + phase * .33);
                world.y += phase * (1.20 + fract(seed * 10.2) * 1.42);
                gl_Position = uProjection * vec4(world, 1.0);
                gl_PointSize = clamp(uPointScale * (1.0 + fract(seed * 3.4) * .8) / gl_Position.w, 1.5, 7.0);
                vAlpha = smoothstep(0.0, .12, phase) * (1.0 - smoothstep(.40, 1.0, phase)) * .75;
            }
            vTint = aTint;
        }
    """.trimIndent()

    val sparksFragment = """
        #version 300 es
        precision highp float;
        in vec3 vTint;
        in float vAlpha;
        in float vFlare;
        out vec4 frag;
        void main() {
            vec2 p = abs(gl_PointCoord - vec2(.5)) * 2.0;
            float radius = length(p);
            float dotMask = 1.0 - smoothstep(.18, .90, radius);
            if (vFlare > .5) {
                float rays = exp(-p.x * 21.0 - p.y * 2.8) + exp(-p.y * 21.0 - p.x * 2.8);
                dotMask = exp(-radius * 5.6) * .72 + rays * .48;
            }
            frag = vec4(vTint * vAlpha * dotMask, 1.0);
        }
    """.trimIndent()

    val rainFragment = """
        #version 300 es
        precision mediump float;
        uniform float uTime;
        uniform float uAspect;
        in vec2 vUv;
        out vec4 frag;
        void main() {
            vec2 p = vec2(vUv.x * uAspect + vUv.y * .14, vUv.y + uTime * .79) * vec2(58.0, 11.0);
            vec2 id = mod(floor(p), 84.0);
            float chance = fract(sin(dot(id, vec2(7.16, 31.3))) * 402.1);
            vec2 t = fract(p);
            float drop = (1.0 - smoothstep(.012, .11, abs(t.x - chance))) *
                smoothstep(.17, .37, t.y) * (1.0 - smoothstep(.57, .82, t.y)) * step(.70, chance);
            frag = vec4(.50, .69, .92, drop * .25);
        }
    """.trimIndent()

    val creditVertex = """
        #version 300 es
        uniform vec4 uRect;
        out vec2 vUv;
        void main() {
            vec2 p = vec2(float(gl_VertexID & 1), float((gl_VertexID >> 1) & 1));
            vUv = vec2(p.x, 1.0 - p.y);
            gl_Position = vec4(uRect.xy + p * uRect.zw, 0.0, 1.0);
        }
    """.trimIndent()

    val creditFragment = """
        #version 300 es
        precision mediump float;
        uniform sampler2D uCredit;
        in vec2 vUv;
        out vec4 frag;
        void main() {
            frag = texture(uCredit, vUv);
        }
    """.trimIndent()
}
