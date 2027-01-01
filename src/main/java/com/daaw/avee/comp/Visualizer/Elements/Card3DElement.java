package com.daaw.avee.comp.Visualizer.Elements;

/**
 * Kartu 3D beneran: rounded-box slab dengan ketebalan/sisi dan perspektif
 * kamera, muka depan bertekstur TargetImage composition (sampul + judul +
 * spectrum), sisi/back berwarna solid dengan rim light. Gerak beat datang
 * dari property MVariableFloat (rotX/rotY/rotZ/posY/zoom) yang di template
 * diisi measure Beat/BeatCamShakeRotLess, jadi kartu goyang, bounce, dan
 * pulse mengikuti beat lagu seperti template visualizer pada umumnya.
 *
 * Beda dari Box3D (efek Cubiq lama): Box3D memetakan tekstur kubus dengan
 * UV terbalik/rotasi 90 derajat dan mate digelapkan 0.35 sehingga kartu
 * tampil tipis gelap teks terbalik. Elemen ini khusus kartu: UV muka lurus,
 * warna tidak digelapkan, latar transparan di luar kartu.
 */
public class Card3DElement extends ReEffectElements.Base {
    public Card3DElement() {
        super("Card3D", """
precision highp float;
precision mediump int;
precision lowp sampler2D;

uniform sampler2D u_texture;
uniform float u_aspectRatio;
uniform float u_time;

// Ukuran kartu (half extents) + radius sudut + ketebalan.
uniform float u_cardW;
uniform float u_cardH;
uniform float u_cardT;
uniform float u_corner;
// Pose kartu (radian / offset layar). Di template diisi measure beat.
uniform float u_rotX;
uniform float u_rotY;
uniform float u_rotZ;
uniform float u_posX;
uniform float u_posY;
uniform float u_zoom;
// Warna sisi + kekuatan rim/glow tepi.
uniform float u_sideR;
uniform float u_sideG;
uniform float u_sideB;
uniform float u_rim;
// Crop vertikal tekstur muka: composition dirender seukuran kanvas
// portrait, kartu landscape; tanpa crop muka gepeng vertikal.
uniform float u_faceCrop;

varying vec2 vTexCoord;

mat3 rotX(float a) {
    float c = cos(a), s = sin(a);
    return mat3(1.0, 0.0, 0.0,  0.0, c, s,  0.0, -s, c);
}
mat3 rotY(float a) {
    float c = cos(a), s = sin(a);
    return mat3(c, 0.0, -s,  0.0, 1.0, 0.0,  s, 0.0, c);
}
mat3 rotZ(float a) {
    float c = cos(a), s = sin(a);
    return mat3(c, s, 0.0,  -s, c, 0.0,  0.0, 0.0, 1.0);
}

float sdRoundBox(vec3 p, vec3 b, float r) {
    vec3 q = abs(p) - b;
    return length(max(q, 0.0)) + min(max(q.x, max(q.y, q.z)), 0.0) - r;
}

void main() {
    vec2 p = vTexCoord * 2.0 - 1.0;
    p.x *= u_aspectRatio;

    vec3 halfExt = vec3(u_cardW, u_cardH, u_cardT);
    float r = min(u_corner, u_cardT);
    vec3 b = halfExt - r;

    // Kamera perspektif di +Z melihat ke -Z; zoom menggerakkan kamera.
    vec3 ro = vec3(0.0, 0.0, 3.4 / max(u_zoom, 0.2));
    vec3 rd = normalize(vec3(p.x, p.y, -1.55));

    // Ke ruang kartu: geser pusat lalu rotasi balik (Z, X, Y).
    mat3 invRot = rotY(-u_rotY) * rotX(-u_rotX) * rotZ(-u_rotZ);
    vec3 center = vec3(u_posX, u_posY, 0.0);
    vec3 lro = invRot * (ro - center);
    vec3 lrd = invRot * rd;

    float t = 0.0;
    float minD = 1e5;
    bool hit = false;
    for (int i = 0; i < 64; i++) {
        vec3 pos = lro + lrd * t;
        float d = sdRoundBox(pos, b, r);
        minD = min(minD, d);
        if (d < 0.0012) { hit = true; break; }
        t += max(d * 0.92, 0.0025);
        if (t > 9.0) break;
    }

    // Bayangan lembut di lantai bawah kartu (selalu digambar, alpha kecil).
    float proj = 1.55 * u_zoom / 3.4;
    float bottomY = u_posY - u_cardH * proj - 0.09;
    vec2 sp = vec2(p.x - u_posX, (p.y - bottomY) * 3.0);
    float shadow = smoothstep(1.0, 0.25, length(sp / vec2(u_cardW * proj * 1.15, 0.40))) * 0.38;
    vec4 outCol = vec4(vec3(0.0), shadow);

    if (hit) {
        vec3 pos = lro + lrd * t;
        // Normal dari gradien SDF (tetrahedron).
        vec2 e = vec2(1.0, -1.0) * 0.0016;
        vec3 nor = normalize(
            e.xyy * sdRoundBox(pos + e.xyy, b, r) +
            e.yyx * sdRoundBox(pos + e.yyx, b, r) +
            e.yxy * sdRoundBox(pos + e.yxy, b, r) +
            e.xxx * sdRoundBox(pos + e.xxx, b, r));
        // Normal dunia buat lighting.
        mat3 fwdRot = rotZ(u_rotZ) * rotX(u_rotX) * rotY(u_rotY);
        vec3 wnor = fwdRot * nor;

        vec3 lightDir = normalize(vec3(-0.45, 0.75, 0.85));
        float dif = clamp(dot(wnor, lightDir), 0.0, 1.0);
        vec3 viewDir = normalize(ro - (center + fwdRot * pos));
        float fres = pow(1.0 - clamp(dot(wnor, viewDir), 0.0, 1.0), 3.0);
        vec3 halfVec = normalize(lightDir + viewDir);
        float spec = pow(clamp(dot(wnor, halfVec), 0.0, 1.0), 42.0);

        vec3 sideCol = vec3(u_sideR, u_sideG, u_sideB);
        vec3 col;
        float alpha = 1.0;
        if (nor.z > 0.55 && pos.z > 0.0) {
            // Muka depan: tekstur komposisi lurus, tidak digelapkan.
            vec2 uv = pos.xy / (2.0 * halfExt.xy) + 0.5;
            uv.y = 0.5 + (uv.y - 0.5) * clamp(u_faceCrop, 0.1, 1.0);
            vec4 tex = texture2D(u_texture, clamp(uv, 0.001, 0.999));
            col = tex.rgb * (0.82 + 0.30 * dif);
            col += spec * 0.22;
            col += fres * u_rim * vec3(0.25, 0.85, 1.0);
            alpha = max(tex.a, 1.0);
        } else if (nor.z < -0.55 && pos.z < 0.0) {
            // Punggung kartu: warna sisi lebih gelap + gradasi.
            col = sideCol * (0.45 + 0.35 * dif + 0.25 * (pos.y / halfExt.y * 0.5 + 0.5));
            col += fres * u_rim * vec3(0.25, 0.85, 1.0);
        } else {
            // Sisi tebal kartu: warna solid, terang di sisi kena cahaya.
            col = sideCol * (0.55 + 0.85 * dif);
            col += spec * 0.35;
            col += fres * u_rim * 1.4 * vec3(0.25, 0.85, 1.0);
        }
        // Tepi anti-alias halus dari jarak SDF minimum sepanjang ray.
        float edge = clamp(1.0 - minD / 0.012, 0.0, 1.0);
        outCol = vec4(col, alpha * max(edge, 0.92));
    } else {
        // Glow tipis di sekeliling kartu biar siluet 3D-nya kebaca.
        float glow = clamp(1.0 - minD / 0.16, 0.0, 1.0);
        glow *= glow * u_rim * 0.55;
        outCol.rgb += glow * vec3(0.10, 0.55, 0.75);
        outCol.a = max(outCol.a, glow);
    }

    gl_FragColor = outCol;
}
""", new Object[][]{
                {"cardW", 0.46f}, {"cardH", 0.62f}, {"cardT", 0.045f}, {"corner", 0.045f},
                {"rotX", 0.10f}, {"rotY", -0.42f}, {"rotZ", 0.0f},
                {"posX", 0.0f}, {"posY", 0.06f}, {"zoom", 1.0f},
                {"sideR", 0.05f}, {"sideG", 0.35f}, {"sideB", 0.55f}, {"rim", 0.55f},
                {"faceCrop", 0.45f}});
    }
}
