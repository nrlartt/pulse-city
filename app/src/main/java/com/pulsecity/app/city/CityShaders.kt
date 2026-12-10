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
        uniform vec4 uAtmosphere;
        uniform vec4 uCalendar;
        uniform float uTime;
        uniform float uAspect;
        uniform float uHorizon;
        uniform sampler2D uArtwork;
        uniform float uArtworkAspect;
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

        vec3 illustratedSky(float style, float weather, float daylight) {
            // Keep the landscape horizon and main illustration in frame on both the launcher and the wide preview.
            float wide = smoothstep(.70, 1.45, uAspect);
            vec2 crop = min(vec2(1.0), vec2(uAspect / uArtworkAspect, uArtworkAspect / uAspect));
            float wideCenter = style == 5.0 ? .51 : style == 6.0 ? .49 : style == 7.0 ? .43 : .52;
            crop.y = mix(crop.y, max(crop.y, .57), wide);
            vec2 uv = vec2(.5, mix(.5, wideCenter, wide)) + (vec2(vUv.x, 1.0 - vUv.y) - .5) * crop;
            vec2 drift = vec2(.0017 * sin(uTime * .15 + uv.y * 8.0), .0011 * cos(uTime * .11 + uv.x * 8.0));
            vec3 art = texture(uArtwork, uv + drift).rgb;
            float luminance = dot(art, vec3(.2126, .7152, .0722));
            if (style == 5.0) {
                float aurora = smoothstep(.035, .31, art.g - art.r) * smoothstep(.30, .77, vUv.y);
                art += vec3(.03, .13, .09) * aurora * (.40 + .33 * sin(uTime * .34 + uv.x * 6.0 - uv.y * 11.0));
            } else if (style == 7.0) {
                float corona = smoothstep(.29, .68, art.r - art.b) * smoothstep(.61, .86, vUv.y);
                art += vec3(.19, .09, .024) * corona * (.22 + .20 * sin(uTime * .29 + uv.y * 9.0));
            }
            float nightGrade = (1.0 - smoothstep(.18, .8, daylight)) * (style == 5.0 || style == 7.0 ? .30 : .69);
            vec3 moonTone = mix(vec3(.34, .48, .68), vec3(.47, .59, .79), uCalendar.z);
            art = mix(art, art * moonTone, nightGrade);
            art += vec3(.10, .045, .014) * uCalendar.x * smoothstep(.28, .85, vUv.y);
            art = mix(art, art * vec3(.86, 1.0, 1.12), uCalendar.w * .37);
            if (weather > 1.5) {
                float fog = 1.0 - step(.5, abs(weather - 3.0));
                float storm = 1.0 - step(.5, abs(weather - 5.0));
                float snow = 1.0 - step(.5, abs(weather - 6.0));
                float veil = smoothstep(.28, .82, noise(vec2(uv.x * 8.0 + uTime * .022, uv.y * 18.0)));
                float horizonGap = (uv.y - .56) * 6.6;
                float horizonMist = exp(-horizonGap * horizonGap);
                vec3 rainInk = mix(vec3(.044, .111, .177), vec3(.44, .58, .71), daylight);
                if (style == 7.0) rainInk = mix(rainInk, vec3(.21, .13, .116), .56);
                art = mix(art, art * .66 + rainInk * (.12 + .22 * luminance), (.25 + .27 * storm) * veil);
                art = mix(art, rainInk + vec3(.08, .10, .11), horizonMist * (.15 * veil + fog * .39 + snow * .17));
            }
            float statusShade = smoothstep(.82, 1.0, vUv.y) * mix(.28, .04, wide);
            return art * (1.0 - statusShade);
        }
        void main() {
            float style = uAtmosphere.x;
            float weather = uAtmosphere.y;
            float daylight = uAtmosphere.z;
            if (uArtworkAspect > .0) {
                frag = vec4(illustratedSky(style, weather, daylight), 1.0);
                return;
            }
            bool harbor = style == 1.0;
            bool blueprint = style == 2.0;
            bool neon = style == 4.0;
            bool night = daylight < .32;
            vec3 zenith = vec3(.048, .098, .176);
            vec3 horizon = vec3(.28, .46, .59);
            vec3 light = vec3(.51, .74, .84);
            if (night) {
                zenith = vec3(.016, .022, .066);
                horizon = vec3(.14, .22, .37);
                light = vec3(.69, .80, 1.0);
            }
            if (harbor) {
                zenith = night ? vec3(.035, .028, .088) : vec3(.19, .097, .23);
                horizon = night ? vec3(.44, .24, .32) : vec3(.98, .48, .36);
                light = vec3(1.0, .72, .42);
            } else if (blueprint) {
                zenith = vec3(.016, .051, .125);
                horizon = vec3(.10, .29, .50);
                light = vec3(.30, .70, .94);
            } else if (neon) {
                zenith = vec3(.033, .015, .078);
                horizon = vec3(.35, .13, .52);
                light = vec3(.75, .52, 1.0);
            }
            float sky = smoothstep(uHorizon - .10, 1.0, vUv.y);
            vec3 color = mix(horizon, zenith, sky);
            color += vec3(.18, .079, .028) * uCalendar.x * (1.0 - sky);
            float overcast = step(1.5, weather);
            float fog = 1.0 - step(.5, abs(weather - 3.0));
            float storm = 1.0 - step(.5, abs(weather - 5.0));
            float snow = 1.0 - step(.5, abs(weather - 6.0));
            vec3 weatherHorizon = mix(vec3(.20, .28, .39), vec3(.56, .69, .76), daylight);
            weatherHorizon = mix(weatherHorizon, vec3(.17, .25, .37), storm * .78);
            weatherHorizon = mix(weatherHorizon, vec3(.69, .78, .81), fog * daylight * .39);
            if (harbor || blueprint || neon) weatherHorizon = mix(weatherHorizon, horizon, .30);
            vec3 weatherZenith = mix(vec3(.032, .047, .086), vec3(.13, .23, .30), daylight);
            color = mix(color, mix(weatherHorizon, weatherZenith, sky), overcast * (.70 + storm * .21));
            float sunX = night ? .72 : mix(.17, .84, uCalendar.y);
            float elevation = night ? .09 : .05 + .17 * sin(3.14159 * uCalendar.y);
            vec2 p = vec2((vUv.x - sunX) * uAspect, vUv.y - min(.91, uHorizon + elevation));
            float distanceToLight = length(p);
            float visibleLight = (1.0 - overcast * .94) * (blueprint ? .20 : 1.0);
            color += light * exp(-distanceToLight * (harbor ? 5.4 : 10.0)) * (.37 * visibleLight);
            float lightSize = harbor ? .054 : (night ? .027 : .041);
            float disk = 1.0 - smoothstep(lightSize - .001, lightSize + .001, distanceToLight);
            if (night) disk *= .08 + .92 * uCalendar.z;
            color = mix(color, light * 1.13, disk * visibleLight * (harbor ? .88 : .68));
            if (night && overcast < .5 && !blueprint) {
                vec2 starUv = vec2(vUv.x * uAspect, vUv.y) * 153.0;
                vec2 starCell = floor(starUv);
                float brightness = hash(starCell);
                float star = step(.989, brightness) * (1.0 - smoothstep(.07, .34, length(fract(starUv) - .5)));
                color += (neon ? vec3(.64, .37, .77) : vec3(.27, .37, .54)) * star * smoothstep(.64, .96, vUv.y);
            }
            if (overcast > .0 || harbor) {
                vec2 drift = vec2(vUv.x * max(uAspect, .55) * 8.4 - uTime * .032, vUv.y * 20.0);
                float cloudField = noise(drift) * .74 + noise(drift * 2.42) * .26;
                float cloud = smoothstep(.40, .83, cloudField) * smoothstep(uHorizon - .12, uHorizon + .25, vUv.y);
                vec3 cloudTint = mix(vec3(.07, .11, .17), vec3(.47, .59, .68), daylight);
                cloudTint = mix(cloudTint, vec3(.048, .085, .13), storm * .90);
                if (harbor) cloudTint = mix(cloudTint, vec3(.34, .15, .22), .38);
                color = mix(color, cloudTint, cloud * (.30 + storm * .49 + snow * .14));
            }
            if (fog > .0) {
                float mistGap = (vUv.y - uHorizon - .05) * 5.0;
                float mist = exp(-mistGap * mistGap);
                color = mix(color, weatherHorizon, mist * .55);
            }
            if (blueprint && overcast < .5) {
                vec2 ruler = abs(fract(vec2(vUv.x * uAspect, vUv.y) * 14.0) - .5);
                float axes = 1.0 - smoothstep(.009, .029, min(ruler.x, ruler.y));
                color += vec3(.054, .16, .22) * axes * smoothstep(uHorizon - .08, 1.0, vUv.y) * .36;
            }
            float vignette = 1.0 - .21 * smoothstep(.23, .76, length((vUv - .5) * vec2(1.0, .81)));
            color = color * vignette + (hash(gl_FragCoord.xy) - .5) * .007;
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
        uniform vec4 uWindowPulse;
        out vec3 vLocal;
        out vec3 vWorld;
        out vec3 vNormal;
        flat out vec3 vScale;
        flat out vec3 vColor;
        flat out float vSeed;
        flat out float vMaterial;
        flat out float vRisk;
        flat out vec2 vPulse;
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
            float pulseFloor = .5 + (uWindowPulse.y - aPlace.y) / max(aScale.y, .02);
            float pulseAmount = distance(aPlace.xz, uWindowPulse.xz) < .24 ? uWindowPulse.w : 0.0;
            vPulse = vec2(pulseFloor, pulseAmount);
            gl_Position = uProjection * vec4(world, 1.0);
        }
    """.trimIndent()

    val cityFragment = """
        #version 300 es
        precision highp float;
        uniform vec3 uEye;
        uniform vec4 uAtmosphere;
        uniform vec4 uCalendar;
        uniform float uTime;
        uniform vec3 uPulseTint;
        uniform float uRoofGlow;
        uniform float uSnowCover;
        uniform sampler2D uPlatformCredit;
        uniform float uPlatformCreditVisible;
        in vec3 vLocal;
        in vec3 vWorld;
        in vec3 vNormal;
        flat in vec3 vScale;
        flat in vec3 vColor;
        flat in float vSeed;
        flat in float vMaterial;
        flat in float vRisk;
        flat in vec2 vPulse;
        out vec4 frag;

        float hash(vec2 p) {
            return fract(sin(dot(p, vec2(17.127, 91.713))) * 43758.5453);
        }
        float stroke(float distance, float width) {
            return 1.0 - smoothstep(width, width + fwidth(distance), distance);
        }
        void main() {
            float style = uAtmosphere.x;
            float weather = uAtmosphere.y;
            float daylight = uAtmosphere.z;
            bool harbor = style == 1.0;
            bool blueprint = style == 2.0;
            bool neon = style == 4.0;
            bool aurora = style == 5.0;
            bool porcelain = style == 6.0;
            bool eclipse = style == 7.0;
            bool coast = style == 8.0;
            bool alpine = style == 9.0;
            vec3 n = normalize(vNormal);
            vec3 light = normalize(vec3(-.59, .79, .42));
            float direct = max(0.0, dot(n, light));
            float diffuse = mix(.28, .45, daylight) * (weather > 1.5 ? .76 : 1.0);
            float lighting = .61 + diffuse * direct + .13 * max(0.0, n.y);
            vec3 tint = harbor ? vec3(1.22, .98, .85) : vec3(.89, 1.04, 1.14);
            if (neon) tint = vec3(.94, .83, 1.28);
            if (aurora) tint = vec3(.78, 1.07, 1.17);
            if (porcelain) tint = vec3(1.06, 1.08, 1.16);
            if (eclipse) tint = vec3(1.24, .99, .78);
            if (coast) tint = vec3(.96, 1.08, 1.09);
            if (alpine) tint = vec3(1.02, 1.01, 1.18);
            tint *= mix(vec3(1.0), vec3(.84, .94, 1.16), uCalendar.w * .38);
            vec3 color = vColor * lighting * tint;
            if (vMaterial == 1.0) {
                vec3 shell = vec3(.094, .135, .197) + vColor * (.19 + vSeed * .11);
                if (harbor) shell += vec3(.11, .053, .028);
                if (blueprint) shell = vec3(.028, .124, .222) + vColor * .075;
                if (neon) shell += vec3(.04, .001, .066);
                if (aurora) shell = vec3(.025, .086, .125) + vColor * .11;
                if (porcelain) shell = mix(vec3(.31, .43, .60), vec3(.79, .81, .74), .43 + daylight * .39);
                if (eclipse) shell = vec3(.072, .045, .046) + vColor * .13;
                if (coast) shell = vec3(.13, .19, .20) + vColor * .13;
                if (alpine) shell = vec3(.17, .20, .29) + vColor * .15;
                color = shell * lighting * tint;
                if (abs(n.y) < .72) {
                    float h = abs(n.x) > abs(n.z) ? vLocal.z : vLocal.x;
                    float sideLength = abs(n.x) > abs(n.z) ? vScale.z : vScale.x;
                    vec2 grid = max(vec2(2.0), floor(vec2(sideLength * 2.75, vScale.y * 3.28)));
                    vec2 tiles = vec2(h, vLocal.y) * grid;
                    vec2 pane = abs(fract(tiles) - vec2(.5));
                    float frames = stroke(pane.x, .323) * stroke(pane.y, .255);
                    float lit = step(.28, hash(floor(tiles) + vec2(vSeed * 59.0, n.x * 3.1 + n.z * 6.8)));
                    float detail = 1.0 - smoothstep(.32, 1.05, length(fwidth(tiles)));
                    float edge = stroke(min(h, 1.0 - h), .042);
                    if (blueprint) {
                        float seam = stroke(min(fract(tiles.y), 1.0 - fract(tiles.y)), .035) * detail;
                        float upright = stroke(min(fract(tiles.x), 1.0 - fract(tiles.x)), .028) * detail;
                        float trim = stroke(min(vLocal.y, 1.0 - vLocal.y), .032);
                        color += vec3(.16, .46, .64) * (.26 * seam + .21 * upright + .74 * edge + .51 * trim);
                        color += vColor * frames * detail * (.18 + .51 * lit);
                    } else if (porcelain) {
                        vec3 glaze = mix(vec3(.06, .16, .32), vColor, .52);
                        color = mix(color, glaze * (.62 + .30 * lit + .16 * direct), frames * detail * .91);
                        float cornice = stroke(min(fract(tiles.y), 1.0 - fract(tiles.y)), .035) * detail;
                        color -= vec3(.15, .17, .13) * cornice * .49;
                        color += vec3(.21, .22, .23) * edge * .40;
                    } else {
                        float emission = mix(1.07, .77, daylight);
                        color = mix(color, color * .57 + vColor * (.095 + lit * emission), frames * detail);
                        color += vColor * edge * (.16 + .19 * direct);
                    }
                    if (vRisk > .0) {
                        float zig = .38 + .31 * (vLocal.y - .5) + .07 * sin(vLocal.y * 31.0 + vSeed * 8.0);
                        float crack = stroke(abs(h - zig), .014);
                        color = mix(color, color * .23 + vec3(.29, .055, .11), crack * .87);
                    }
                    vec2 window = floor(vec2(.52, vPulse.x) * grid);
                    if (vPulse.y > 0.0 && all(equal(floor(tiles), window))) {
                        float glow = exp(-dot(pane, pane) * 14.0) * .28;
                        color = mix(color, uPulseTint * 1.22, clamp(vPulse.y * (frames * .94 + glow), 0.0, 1.0));
                    }
                } else if (n.y > .0) {
                    float mid = max(abs(vLocal.x - .5), abs(vLocal.z - .5));
                    color += vColor * (stroke(abs(mid - .36), .016) * .33 + .13);
                    if (porcelain) color = mix(color, vec3(.14, .31, .56) * lighting, smoothstep(.15, .28, mid) * .74);
                    if (eclipse) color += vec3(.33, .18, .071) * stroke(abs(mid - .42), .019);
                    if (blueprint) {
                        float center = stroke(min(abs(vLocal.x - .5), abs(vLocal.z - .5)), .017);
                        color += vec3(.15, .47, .65) * (stroke(abs(mid - .45), .022) + center * .39);
                    }
                }
            } else if (vMaterial == 2.0) {
                color = vColor * (.66 + .38 * direct);
                // Aggregate market sentiment adds a subtle grade to street and roof accents only.
                vec3 marketGrade = uAtmosphere.w >= 0.0 ? vec3(.82, 1.17, .99) : vec3(.93, .94, 1.24);
                color *= mix(vec3(1.0), marketGrade, abs(uAtmosphere.w) * .48);
            } else if (vMaterial == 8.0) {
                color = vColor * (.52 + .12 * direct + 1.65 * min(vPulse.y * 3.0, uRoofGlow));
            } else if ((vMaterial == 5.0 || vMaterial == ${CityScene.PLATFORM_MATERIAL}) && n.y < .65) {
                color += vec3(.02, .044, .057) * stroke(abs(vLocal.y - .13), .036);
            } else if (vMaterial == 7.0 && blueprint && n.y > .6) {
                float border = max(abs(vLocal.x - .5), abs(vLocal.z - .5));
                float plan = stroke(abs(border - .445), .014) + stroke(abs(border - .36), .005) * .44;
                color += vec3(.10, .36, .54) * plan;
            } else if (vMaterial == 6.0) {
                vec3 line = vWorld;
                vec2 f = abs(fract(line.xz / 2.5) - .5);
                float grid = (stroke(f.x, .013) + stroke(f.y, .013)) *
                    (1.0 - smoothstep(44.0, 94.0, length(line.xz)));
                float waves = sin(vWorld.z * 3.9 + sin(vWorld.x * 1.73 + uTime * .4) * .88 - uTime * .87);
                float ripple = smoothstep(.08, .97, waves) * (1.0 - smoothstep(.33, 1.24, fwidth(vWorld.z * 3.9)));
                float shoreGap = (vWorld.x - 13.0) * .064;
                float reflection = exp(-shoreGap * shoreGap) * (.22 + ripple * .78);
                if (aurora || porcelain || eclipse || coast || alpine) {
                    vec3 reflectionTint = aurora ? vec3(.016, .24, .19) : porcelain ? vec3(.29, .38, .55) :
                        eclipse ? vec3(.30, .105, .031) : coast ? vec3(.075, .17, .15) : vec3(.19, .19, .30);
                    float reflectionGap = vWorld.x * .052;
                    float nearReflection = exp(-reflectionGap * reflectionGap) * (.17 + ripple * .49);
                    color += reflectionTint * nearReflection;
                } else if (harbor) {
                    color += vec3(.16, .056, .026) * reflection * (.54 + .46 * daylight);
                    color += vec3(.043, .018, .039) * grid * .42;
                } else if (blueprint) {
                    vec2 major = abs(fract(line.xz / 10.0) - .5);
                    float axes = (stroke(major.x, .004) + stroke(major.y, .004)) * (1.0 - smoothstep(52.0, 110.0, length(line.xz)));
                    color += vec3(.025, .135, .225) * grid + vec3(.017, .123, .195) * axes;
                } else {
                    color += vec3(.043, .105, .155) * grid * .62 + vec3(.009, .043, .062) * reflection * .40;
                    if (neon) color += vec3(.102, .027, .172) * reflection;
                }
            }
            if (uSnowCover > 0.0 && n.y > .64 && vMaterial != 6.0 && vMaterial != 2.0 && vMaterial != 8.0) {
                float pattern = hash(floor(vWorld.xz * 11.0));
                float snowCover = uSnowCover * (smoothstep(.14, .85, pattern) * .18 + (vMaterial == 1.0 ? .66 : .56));
                vec3 frost = mix(vec3(.34, .48, .64), vec3(.72, .84, .91), daylight);
                color = mix(color, frost * (.77 + .24 * direct), snowCover);
            }
            if (uPlatformCreditVisible > .5 && vMaterial == ${CityScene.PLATFORM_MATERIAL} && n.y > .65) {
                vec2 uv = vec2(
                    (${PlatformCredit.MAX_Z} - vWorld.z) / (${PlatformCredit.MAX_Z} - ${PlatformCredit.MIN_Z}),
                    (vWorld.x - ${PlatformCredit.MIN_X}) / (${PlatformCredit.MAX_X} - ${PlatformCredit.MIN_X})
                );
                vec2 dx = dFdx(uv);
                vec2 dy = dFdy(uv);
                if (all(greaterThanEqual(uv, vec2(0.0))) && all(lessThanEqual(uv, vec2(1.0)))) {
                    vec4 credit = textureGrad(uPlatformCredit, uv, dx, dy);
                    float lightDeck = step(.47, dot(color, vec3(.2126, .7152, .0722)));
                    vec3 ink = mix(vec3(.83, .90, .92), vec3(.095, .16, .23), lightDeck);
                    vec3 pigment = uv.x < ${PlatformCredit.LOGO_U_END} ? credit.rgb : ink * credit.a;
                    color = color * (1.0 - credit.a) + pigment;
                }
            }
            vec3 fog = harbor ? vec3(.43, .23, .28) : vec3(.09, .15, .23);
            if (blueprint) fog = vec3(.054, .147, .252);
            if (neon) fog = vec3(.14, .072, .252);
            if (aurora) fog = vec3(.035, .13, .19);
            if (porcelain) fog = vec3(.54, .64, .73) * (.55 + .45 * daylight);
            if (eclipse) fog = vec3(.25, .129, .103);
            if (coast) fog = vec3(.19, .30, .31);
            if (alpine) fog = vec3(.28, .31, .43);
            if (weather > 1.5) {
                vec3 damp = mix(vec3(.09, .15, .22), vec3(.34, .45, .53), daylight);
                if (weather == 5.0) damp *= .51;
                fog = mix(fog, damp, .63);
            }
            float distanceToEye = length(uEye - vWorld);
            float distanceFog = weather == 3.0
                ? smoothstep(22.0, 83.0, distanceToEye)
                : smoothstep(31.0, 128.0, distanceToEye);
            color = mix(color, fog, distanceFog * (weather == 3.0 ? .84 : .61));
            float alpha = vMaterial == 6.0 ? 1.0 - smoothstep(80.0, 143.0, distanceToEye) : 1.0;
            if (vMaterial == 6.0 && (aurora || porcelain || eclipse || coast || alpine)) {
                alpha = (1.0 - smoothstep(25.0, 83.0, distanceToEye)) * (porcelain ? .49 : .53);
            }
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

    val precipitationFragment = """
        #version 300 es
        precision highp float;
        uniform float uTime;
        uniform float uAspect;
        uniform float uFallingSnow;
        uniform vec4 uAtmosphere;
        in vec2 vUv;
        out vec4 frag;
        float random(vec2 cell) {
            return fract(sin(dot(cell, vec2(7.16, 31.3))) * 402.1);
        }
        float rainLayer(vec2 uv, float strength) {
            vec2 p = vec2(uv.x + uv.y * .21, uv.y + uTime * mix(.64, .87, strength)) * vec2(62.0, 13.0);
            vec2 id = floor(p);
            float chance = random(id);
            vec2 t = fract(p);
            float shape = (1.0 - smoothstep(.018, .072, abs(t.x - fract(chance * 13.0)))) *
                smoothstep(.19, .49, t.y) * (1.0 - smoothstep(.60, .83, t.y));
            return shape * step(mix(.86, .75, strength), chance);
        }
        float snowLayer(vec2 uv, float cells, float speed, float layer) {
            vec2 p = vec2(uv.x + sin(uv.y * 6.0 + layer + uTime * .44) * .042,
                uv.y + uTime * speed) * cells;
            vec2 cell = floor(p);
            float seed = random(cell + layer);
            vec2 center = .24 + .52 * vec2(fract(seed * 19.1), fract(seed * 33.7));
            float radius = .027 + .065 * seed;
            float distance = length(fract(p) - center);
            return (1.0 - smoothstep(radius * .32, radius * 1.8, distance)) * step(.65, seed);
        }
        void main() {
            vec2 uv = vec2(vUv.x * uAspect, vUv.y);
            if (uFallingSnow > .5) {
                float flakes = snowLayer(uv, 28.0, .078, 1.0) * .48;
                flakes += snowLayer(uv + .38, 17.0, .113, 8.0) * .53;
                frag = vec4(.79, .89, 1.0, min(.68, flakes));
            } else {
                float storm = uAtmosphere.y == 5.0 ? 1.0 : 0.0;
                frag = vec4(.56, .75, .92, rainLayer(uv, storm) * mix(.23, .36, storm));
            }
        }
    """.trimIndent()

    val overlayVertex = """
        #version 300 es
        uniform vec4 uRect;
        out vec2 vUv;
        void main() {
            vec2 p = vec2(float(gl_VertexID & 1), float((gl_VertexID >> 1) & 1));
            vUv = vec2(p.x, 1.0 - p.y);
            gl_Position = vec4(uRect.xy + p * uRect.zw, 0.0, 1.0);
        }
    """.trimIndent()

    val overlayFragment = """
        #version 300 es
        precision mediump float;
        uniform sampler2D uCredit;
        uniform float uOpacity;
        in vec2 vUv;
        out vec4 frag;
        void main() {
            frag = texture(uCredit, vUv) * uOpacity;
        }
    """.trimIndent()
}
