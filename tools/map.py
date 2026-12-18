#!/usr/bin/env python3
"""Робить map.js з даних OpenStreetMap: names/admin/water/rivers (місто) і raions/towns (область).
Запуск: python3 tools/map.py <тека з osm даними>. Потрібні shapely і scipy. © OpenStreetMap contributors, ODbL."""
import json, math, sys
from shapely.geometry import shape, Point, Polygon, MultiPolygon, LineString, box
from shapely.ops import unary_union, voronoi_diagram, polygonize, linemerge
from shapely.geometry import MultiPoint
D = sys.argv[1]
load = lambda n: json.load(open(f"{D}/{n}.json"))
K = math.cos(math.radians(48.47))

P = dict(berez=(35.038,48.5265), kalyn=(35.063,48.514), yant=(35.046,48.514), osin=(35.087,48.504), pered=(35.003,48.511), nezl=(34.999,48.526),
 lb3=(35.021,48.529), karav=(35.031,48.5335), samarivka=(35.116,48.536), slob=(35.083,48.532), pivn=(35.137,48.491), kloch=(35.049,48.526), don=(35.014,48.519),
 pravda=(35.067,48.499), inter=(35.098,48.490), vuzol=(35.124,48.477), amur=(35.030,48.501), motor=(34.953,48.549), ihren=(35.205,48.472), prydn=(35.131,48.409),
 smost=(35.157,48.478), pidhor=(35.101,48.569), obuh=(34.855,48.550), perem=(35.077,48.425), sokil=(35.049,48.410), topol=(35.029,48.397), kvart=(35.004,48.409),
 cherv=(34.932,48.484), parus=(34.908,48.479), robo=(35.004,48.455), polya=(35.018,48.447), umz=(34.991,48.436), petr=(34.973,48.476), vokz=(35.015,48.477),
 center=(35.045,48.465), most=(35.041,48.482), diivka=(34.880,48.462), tarom=(34.796,48.450), kodak=(35.134,48.381), dafi=(35.022,48.425), dao=(35.066,48.545),
 nauky=(35.050,48.438), bratske=(35.030,48.337), krasn=(34.975,48.405), aero=(35.090,48.366))
AREA = dict(dnipro=(35.035,48.462), left=(35.065,48.512), right=(34.990,48.440))
T = dict(ilar=(35.276,48.404), samar=(35.225,48.632), syn=(35.525,48.327), pavl=(35.870,48.532), kam=(34.607,48.517), kr=(33.392,47.910), nik=(34.392,47.569), solone=(34.877,48.204),
 yavor=(35.276,48.404), vasyl=(36.030,48.210), apost=(33.718,47.662), sof=(33.867,48.048), pysm=(35.802,48.203), shakht=(36.402,48.351), kryn=(34.459,48.370), tomak=(34.747,47.807),
 pokrs=(36.233,47.981), pokr=(34.115,47.655), zhv=(33.503,48.347), verkh=(34.242,48.484), pyat=(33.706,48.412), petrop=(36.425,48.459), peresh=(35.359,49.018), yur=(36.018,48.746),
 hub=(35.256,48.808), zelen=(33.647,47.567), bozh=(34.114,48.360), marh=(34.649,47.649), viln=(34.023,48.494), mahd=(34.929,48.915), petry=(34.623,48.722), tsar=(34.490,48.943),
 karn=(34.738,48.475), lub=(35.173,48.374), slav=(35.514,48.113))
OUT = dict(zp=(35.118,47.851), khar=(36.25,50.0), polt=(34.55,49.6), kirov=(32.26,48.5), khers=(32.6,46.65), donet=(37.8,48.1), krym=(34.4,45.3), tagan=(38.9,47.2), bryan=(34.4,53.2))

def polys(g): return [] if g.is_empty else [g] if g.geom_type == "Polygon" else [p for x in getattr(g, "geoms", []) for p in polys(x)]

class View:
    def __init__(s, x0, y0, x1, y1):
        s.b = box(x0, y0, x1, y1); s.x0, s.y1 = x0, y1; s.k = 1000 / ((x1 - x0) * K); s.w, s.h = 1000, round((y1 - y0) * s.k)
    def xy(s, p): return round((p[0] - s.x0) * K * s.k), round((s.y1 - p[1]) * s.k)
    def path(s, g, tol, area=0):
        d = ""
        for p in polys(g.intersection(s.b)):
            p = p.simplify(tol)
            if p.area < area: continue
            for r in [p.exterior] + [i for i in p.interiors if Polygon(i).area > area]:
                c = [s.xy(q) for q in r.coords][:-1]; c = [q for i, q in enumerate(c) if q != c[i - 1]]
                if len(c) > 2: d += "M" + "L".join(f"{x} {y}" for x, y in c) + "Z"
        return d

def rel(e):
    ls = [LineString([(q["lon"], q["lat"]) for q in m["geometry"]]) for m in e["members"] if m["type"] == "way" and m.get("geometry") and m["role"] != "inner"]
    return unary_union(list(polygonize(unary_union(ls))))

adm = [(f["properties"], shape(f["geometry"]).buffer(0)) for f in load("admin")["features"]]
get = lambda lvl, part: next((g for t, g in adm if t.get("admin_level") == lvl and part in (t.get("name") or "")), None)
names = ["Амур-Нижньодніпровський", "Індустріальний", "Самарський", "Новокодацький", "Чечелівський", "Шевченківський", "Соборний", "Південний"]
city = {n: get("10", n) for n in names}
print({n: g is not None for n, g in city.items()}, [t.get("official_name") or t.get("old_name") for t, g in adm if t.get("admin_level") == "10" and t.get("name") == "район"], file=sys.stderr)
extra = [g for t, g in adm if t.get("admin_level") == "10" and t.get("name") == "район"]
for g in extra: city["Центральний"] = g
city = {n: g for n, g in city.items() if g is not None}
town = unary_union(list(city.values()))
water = unary_union([g for g in (shape(f["geometry"]).buffer(0) for f in load("water")["features"]) if g.area > 2e-5])

C = View(34.765, 48.325, 35.255, 48.595)
S = lambda p: Point(p[0] * K, p[1])
seeds = {k: S(v) for k, v in P.items()}
vor = list(voronoi_diagram(MultiPoint(list(seeds.values())), envelope=box(34.5 * K, 48.1, 35.6 * K, 48.8)).geoms)
from shapely.affinity import scale
cells = {}
for k, p in seeds.items():
    v = next(c for c in vor if c.contains(p)).intersection(p.buffer(.036))     # далі 4 км від місця вже не воно
    cells[k] = C.path(scale(v, 1 / K, 1, origin=(0, 0)).difference(water), .0006, 2e-6)
O = View(32.95, 47.40, 36.98, 49.22)
raions = {e["tags"]["name"]: rel(e) for e in load("raions")["elements"]}
rivers = [LineString(c) for n, c in load("rivers") if n in ("Дніпро", "Самара") and len(c) > 1]
m = linemerge(unary_union(rivers)).simplify(.01).intersection(O.b)
rv = "".join("M" + "L".join("%d %d" % O.xy(q) for q in l.coords) for l in (m.geoms if hasattr(m, "geoms") else [m]) if l.length > .1)

out = dict(
  city=dict(w=C.w, h=C.h, b=[C.x0, C.y1, K * C.k, C.k], water=C.path(water, .0005, 4e-6), raions={n: C.path(g, .0007) for n, g in city.items()}, cells=cells),
  oblast=dict(w=O.w, h=O.h, b=[O.x0, O.y1, K * O.k, O.k], river=rv, raions={n: O.path(g, .008, 1e-4) for n, g in raions.items()}),
  pos={**P, **AREA, **T, **OUT}, town=list(T),
  raion={k: next((n for n, g in raions.items() if g.contains(Point(v))), "") for k, v in {**T, "dnipro": AREA["dnipro"]}.items()})
open("map.js", "w").write("// Згенеровано tools/map.py. Дані мапи © OpenStreetMap contributors, ODbL\nconst MAP=" + json.dumps(out, ensure_ascii=False, separators=(",", ":")) + ";\n")
print(C.h, O.h, {k: len(json.dumps(v)) for k, v in out["city"].items()}, len(rv), out["raion"], [k for k, v in cells.items() if not v], file=sys.stderr)
