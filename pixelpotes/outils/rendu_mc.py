"""Rendu isométrique avec les vraies textures de Minecraft (blocs et skin), pour les illustrations du guide.
Les textures viennent du jar du jeu : python3 outils/rendu_mc.py <dossier assets/minecraft/textures>"""
import math
import sys
from pathlib import Path
from PIL import Image, ImageEnhance, ImageFilter, ImageDraw

TEX = Path(sys.argv[1]) if len(sys.argv) > 1 else Path('/tmp/mc/assets/minecraft/textures')
TEINTES = {'grass_block_top': (124, 189, 107), 'oak_leaves': (89, 174, 48), 'grass_block_side_overlay': (124, 189, 107),
           'short_grass': (124, 189, 107), 'birch_leaves': (128, 167, 85)}
_cache = {}


def tex(nom):
    if nom in _cache:
        return _cache[nom]
    im = Image.open(TEX / 'block' / f'{nom}.png').convert('RGBA')
    im = im.crop((0, 0, 16, 16))  # textures animées : 1re image
    if nom in TEINTES:
        r, g, b = TEINTES[nom]
        px = im.load()
        for y in range(16):
            for x in range(16):
                p = px[x, y]
                px[x, y] = (p[0] * r // 255, p[1] * g // 255, p[2] * b // 255, p[3])
    if nom == 'grass_block_side':
        over = tex('grass_block_side_overlay')
        im = Image.alpha_composite(im, over)
    _cache[nom] = im
    return im


def ombre(im, f):
    r, g, b, a = im.split()
    rgb = ImageEnhance.Brightness(Image.merge('RGB', (r, g, b))).enhance(f)
    return Image.merge('RGBA', (*rgb.split(), a))


class Scene:
    def __init__(self, w, h, s=40, ox=None, oy=None):
        self.w, self.h, self.s = w, h, s
        self.ox = w / 2 if ox is None else ox
        self.oy = h * 0.55 if oy is None else oy
        self.faces = []

    def p(self, x, y, z):
        a = self.s * math.sqrt(3) / 2
        return (self.ox + (x - z) * a, self.oy + (x + z) * self.s / 2 - y * self.s)

    def cube(self, x, y, z, haut, cote=None, face=None, taille=(1, 1, 1), opacite=1.0):
        """Bloc (ou pavé) : textures du dessus, du côté +x et du côté +z (images PIL)."""
        cote = cote or haut
        face = face or cote
        w, h, d = taille
        cle = x + y + z + (w + h + d) / 3
        P = self.p
        if opacite < 1:
            haut, cote, face = (transparent(t, opacite) for t in (haut, cote, face))
        self.faces.append((cle, 0, haut, P(x, y + h, z), P(x + w, y + h, z), P(x, y + h, z + d), 1.0))
        self.faces.append((cle, 1, cote, P(x + w, y + h, z), P(x + w, y + h, z + d), P(x + w, y, z), 0.8))
        self.faces.append((cle, 2, face, P(x, y + h, z + d), P(x + w, y + h, z + d), P(x, y, z + d), 0.62))

    def bloc(self, x, y, z, nom, cote=None, haut=None, face=None, opacite=1.0):
        t = tex(haut or nom)
        c = tex(cote or nom)
        self.cube(x, y, z, t, c, tex(face) if face else c, opacite=opacite)

    def rendre(self, fond):
        im = fond.copy()
        for cle, _, t, o, ax, ay, f in sorted(self.faces, key=lambda e: (e[0], e[1])):
            t = ombre(t, f)
            tw, th = t.size
            # transformation affine inverse : point écran -> point texture
            (x0, y0), (x1, y1), (x2, y2) = o, ax, ay
            ux, uy = (x1 - x0) / tw, (y1 - y0) / tw
            vx, vy = (x2 - x0) / th, (y2 - y0) / th
            det = ux * vy - uy * vx
            if abs(det) < 1e-9:
                continue
            ia, ib = vy / det, -vx / det
            ic, id_ = -uy / det, ux / det
            coeffs = (ia, ib, -(ia * x0 + ib * y0), ic, id_, -(ic * x0 + id_ * y0))
            calque = t.transform(im.size, Image.AFFINE, coeffs, resample=Image.NEAREST)
            masque = Image.new('L', t.size, 255).transform(im.size, Image.AFFINE, coeffs, resample=Image.NEAREST)
            a = calque.split()[3]
            from PIL import ImageChops
            calque.putalpha(ImageChops.multiply(a, masque))
            im = Image.alpha_composite(im, calque)
        return im


def transparent(t, f):
    r, g, b, a = t.split()
    return Image.merge('RGBA', (r, g, b, a.point(lambda v: int(v * f))))


def objet(nom, taille):
    im = Image.open(TEX / 'item' / f'{nom}.png').convert('RGBA').crop((0, 0, 16, 16))
    return im.resize((taille, taille), Image.NEAREST)


def ciel(w, h, haut=(120, 167, 255), bas=(192, 216, 255)):
    im = Image.new('RGBA', (w, h))
    d = ImageDraw.Draw(im)
    for y in range(h):
        t = y / h
        d.line([(0, y), (w, y)], fill=tuple(int(haut[i] + (bas[i] - haut[i]) * t) for i in range(3)) + (255,))
    return im


def skin(nom='steve'):
    p = TEX / 'entity/player/wide' / f'{nom}.png'
    if not p.exists():
        p = TEX / 'entity/player/slim' / f'{nom}.png'
    return Image.open(p).convert('RGBA')


def joueur(sc, x, y, z, peau, regard=0, tete=None):
    """Joueur debout (1 bloc = 16 px de skin), tourné vers +x/+z. Parties : jambes, corps, bras, tête."""
    k = 1 / 16
    def part(px, py, pz, w, h, d, u, v):
        # UV du skin : dessus (u+d, v), droite (u, v+d), devant (u+d, v+d), gauche (u+d+w, v+d)
        haut = peau.crop((u + d, v, u + d + w, v + d))
        face = peau.crop((u + d, v + d, u + d + w, v + d + h))
        if tete is not None and (u, v) == (0, 0):
            face = tete
            cote = tete
        cote = peau.crop((u, v + d, u + d, v + d + h))
        sc.cube(x + px * k, y + py * k, z + pz * k, haut, cote.transpose(Image.FLIP_LEFT_RIGHT) if False else cote, face,
                taille=(w * k, h * k, d * k))
    # le devant du perso regarde +z : face « devant » = côté +z
    part(4, 0, 6, 4, 12, 4, 0, 16)      # jambe droite
    part(8, 0, 6, 4, 12, 4, 16, 48)     # jambe gauche
    part(4, 12, 6, 8, 12, 4, 16, 16)    # corps
    part(0, 12, 6, 4, 12, 4, 40, 16)    # bras droit
    part(12, 12, 6, 4, 12, 4, 32, 48)   # bras gauche
    part(4, 24, 4, 8, 8, 8, 0, 0)       # tête


if __name__ == '__main__':
    W = 640
    sc = Scene(W, W, s=52, oy=W * 0.42)
    for x in range(-3, 4):
        for z in range(-3, 4):
            sc.bloc(x, -1, z, 'dirt', cote='grass_block_side', haut='grass_block_top')
    for x in range(-3, 0):
        for y in range(0, 3):
            sc.bloc(x, y, -3, 'oak_planks')
    sc.bloc(1, 0, -2, 'oak_log', haut='oak_log_top')
    sc.bloc(1, 1, -2, 'oak_log', haut='oak_log_top')
    for x in range(0, 3):
        for z in range(-3, 0):
            sc.bloc(x, 2, z, 'oak_leaves')
    joueur(sc, 0, 0, 1, skin('steve'))
    im = sc.rendre(ciel(W, W))
    im.resize((320, 320), Image.LANCZOS).save('/tmp/apercu/test_iso.png')
    print('ok')
