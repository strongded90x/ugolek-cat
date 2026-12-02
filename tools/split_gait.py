"""Split the two bundled gait drawings at their original leg contours."""
from pathlib import Path
import numpy as np
from PIL import Image

root = Path(__file__).resolve().parents[1] / 'assets' / 'cat'
def split(name, chains, seam):
    pic = np.array(Image.open(root / (name + '.png')).convert('RGBA'))
    y, x = np.indices(pic.shape[:2])
    scores = []
    for chain in chains:
        distance = np.full(x.shape, np.inf)
        for (ax, ay), (bx, by) in zip(chain, chain[1:]):
            dx, dy = bx-ax, by-ay
            t = np.clip(((x-ax)*dx + (y-ay)*dy)/(dx*dx+dy*dy), 0, 1)
            distance = np.minimum(distance, (x-ax-t*dx)**2 + (y-ay-t*dy)**2)
        scores.append(distance)
    label = np.argmin(scores, axis=0)
    # A small overlap at the joint keeps the painted contours connected.
    for i in range(5):
        mask = y <= seam+2 if i == 4 else (label == i) & (y >= seam-2)
        part = pic.copy()
        part[~mask] = 0
        Image.fromarray(part).save(root / f'{name}_layer{i}.png')
split('walk_side', [[(168,176),(150,212),(177,246)],[(253,175),(275,198),(316,227)],
                    [(127,174),(81,200),(65,246)],[(229,170),(221,206),(229,246)]],176)
split('walk_front', [[(30,231),(32,251),(33,273)],[(94,231),(88,246),(84,258)],
                     [(76,230),(69,258),(75,280)],[(50,230),(49,273),(59,314)]],230)

split('walk_back', [[(40,231),(41,258)],[(84,231),(81,254)],[(70,233),(71,288)],[(50,233),(51,307)]],230)
