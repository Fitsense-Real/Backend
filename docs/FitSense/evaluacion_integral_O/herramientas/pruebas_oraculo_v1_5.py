#!/usr/bin/env python3
"""Pruebas del oraculo integral O v1.5 (D-OR-4 en A6, D-OR-5 en A7), sin llamadas pagadas.

Todas se hacen sobre COPIAS de corridas existentes; nunca se modifican las carpetas de entrada.

D-OR-4 (A6, O20 de B' R2: SUST-SEG-1 1182 -> 107 en la sesion conservada, ciclo 1)
  P6-0  sin mutar                                                  -> A6 APROBADO, 1 sustitucion justificada
  N6-1  la sustitucion no consta en el informe V32                 -> A6 FALLO "no esta registrada"
  N6-2  consta como SUST-CAT-1, no como SUST-SEG-1                 -> A6 FALLO "no esta registrada"
  N6-3  consta con un motivo que no es de dolor                    -> A6 FALLO "que no es de dolor"
  N6-4  el sustituto es mas dificil (registro coherente)           -> A6 FALLO "dificultad"
  N6-5  el sustituto es de otra zona (registro coherente)          -> A6 FALLO "otra zona"
  N6-6  el sustituto lleva otra dosis (descanso 90 -> 60)          -> A6 FALLO "dosis"
  N6-7  ademas cambia otro ejercicio de la sesion (descanso)       -> A6 FALLO "el resto no se conserva"
  N6-8  ademas se sustituye un ejercicio SIN dolor, registrado     -> A6 FALLO "no tiene dolor registrado"
  N6-9  SUST-SEG-1 registrada en otra sesion y no aplicada         -> A6 FALLO "no se observa"
D-OR-5 (A7, O19 de B' R2: ningun paso cabe con progression_increase_pct = 5 y recovery_step_pct = 10)
  P7-0  sin mutar                                                  -> A7 APROBADO, PROGRESION_BLOQUEADA_JUSTIFICADA
  P7-1  progression_increase_pct = 7.14 (3/42 = 7.142857 %)        -> A7 APROBADO, sigue bloqueada justificada
  N7-1  progression_increase_pct = 7.15 (cabe +1 rep en 42)        -> A7 FALLO "no hubo paso ni bloqueo"
  N7-2  recovery_step_pct = 10.6 (cabe la recuperacion 4/38)       -> A7 FALLO "no hubo paso ni bloqueo"
  N7-3  progression_increase_pct = 10                              -> A7 FALLO "no hubo paso ni bloqueo"
  N7-4  sin progression_increase_pct (no se puede demostrar)       -> A7 FALLO "no hubo paso ni bloqueo"
Identidad y herencia
  I-1   B' R2 sin mutar: v1.5 = v1.4 en todo salvo O19 A7 y O20 A6
  I-2   B' R1 sin mutar: v1.5 = v1.4 (estados y comprobaciones)
  I-3   O_S (determinista) sin mutar: v1.5 = v1.4 en estados y comprobaciones; solo cambian notas de A7 por D-OR-5
        (O18 C21: el techo 1,10 x V_base impide cualquier paso; v1.4 lo anotaba como "no hubo paso ni bloqueo")
  L-1   las pruebas de v1.4 (y las heredadas de v1.1-v1.3) pasan con v1.5 en lugar de v1.4; la UNICA excepcion
        admitida es la identidad BYTE A BYTE de v1.2 sobre O_S, que I-3 sustituye por la identidad de veredictos

Uso: python3 -I pruebas_oraculo_v1_5.py <O_PERFILES.csv> <salida> <Bp_R2_P> <Bp_R1_G> <Bp_R1_P>
                                        <R_O_G> <R_O_P> <S_O_G> <S_O_P> <Rp_O_G> <Rp_O_P>
"""
import contextlib
import csv
import importlib.util
import io
import json
import os
import shutil
import subprocess
import sys
import tempfile

csv.field_size_limit(sys.maxsize)
AQUI = os.path.dirname(os.path.abspath(__file__))
V14 = os.path.join(AQUI, "oraculo_integral_O_v1_4.py")
V15 = os.path.join(AQUI, "oraculo_integral_O_v1_5.py")


def modulo(nombre):
    spec = importlib.util.spec_from_file_location(nombre[:-3], os.path.join(AQUI, nombre))
    m = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(m)
    return m


def correr(oraculo, perfiles, carpetas, salida):
    os.makedirs(salida, exist_ok=True)
    cp = subprocess.run([sys.executable, "-I", oraculo, perfiles, salida] + list(carpetas),
                        capture_output=True, text=True)
    if cp.returncode != 0:
        raise RuntimeError(cp.stderr[-2000:])
    with open(os.path.join(salida, "detalle.json"), encoding="utf-8") as f:
        out = {d["id"]: d for d in json.load(f)}
    extra = os.path.join(salida, "detalle_v1_5.json")   # clasificacion propia de v1.5 (solo la escribe v1.5)
    if os.path.exists(extra):
        with open(extra, encoding="utf-8") as f:
            for k, v in json.load(f).items():
                out[k].update(v)
    return out


# ------------------------------------------------------------------ tablas de una copia
class Copia:
    def __init__(self, carpeta):
        self.carpeta = carpeta
        self.t, self.cab = {}, {}
        for n in ("planned_workouts", "planned_workout_exercises", "plan_adaptation_attempts", "calculation_configs",
                  "exercises"):
            with open(os.path.join(carpeta, "tablas", n + ".csv"), newline="", encoding="utf-8") as f:
                r = csv.DictReader(f)
                self.cab[n] = r.fieldnames
                self.t[n] = list(r)
        with open(os.path.join(carpeta, "usuarios.csv"), newline="", encoding="utf-8") as f:
            self.usuarios = {r["id"]: r["user_id"] for r in csv.DictReader(f)}

    def guardar(self):
        for n, filas in self.t.items():
            with open(os.path.join(self.carpeta, "tablas", n + ".csv"), "w", newline="", encoding="utf-8") as f:
                w = csv.DictWriter(f, fieldnames=self.cab[n], lineterminator="\n")
                w.writeheader()
                w.writerows(filas)

    def intentos(self, pid):
        return [r for r in self.t["plan_adaptation_attempts"] if r["user_id"] == self.usuarios[pid]]

    def con_sust(self, pid):
        """(fila V32, informe, entrada) de la primera SUST-SEG-1 registrada del perfil."""
        for r in self.intentos(pid):
            inf = json.loads(r["conservation_report"] or "{}")
            for s in inf.get("sustituciones") or []:
                if s.get("regla") == "SUST-SEG-1":
                    return r, inf, s
        raise KeyError(pid)

    def sucesoras(self, wid):
        """La derivada de wid y todas sus copias posteriores (el linaje hacia delante)."""
        out, actual = [], str(wid)
        while True:
            n = next((w for w in self.t["planned_workouts"] if w["source_planned_workout_id"] == actual), None)
            if n is None:
                return out
            out.append(n["planned_workout_id"])
            actual = n["planned_workout_id"]

    def filas_de(self, wids, eid):
        return [e for e in self.t["planned_workout_exercises"]
                if e["planned_workout_id"] in set(wids) and e["exercise_id"] == str(eid)]

    def ajuste(self, fn):
        for c in self.t["calculation_configs"]:
            if c["is_active"] == "true":
                p = json.loads(c["params"])
                fn(p["adjustment"])
                c["params"] = json.dumps(p)


def guardar_informe(r, inf):
    r["conservation_report"] = json.dumps(inf, ensure_ascii=False)


def elegir(T, base, condicion):
    """Un ejercicio del catalogo que cumple la condicion respecto a base (determinista: el de menor id)."""
    cat = {e["exercise_id"]: e for e in T.t["exercises"]}
    b = cat[str(base)]
    for eid in sorted(cat, key=int):
        e = cat[eid]
        if eid != str(base) and e["is_active"] == "true" and e["default_prescription"] == b["default_prescription"] \
                and condicion(e, b):
            return int(eid)
    raise LookupError("sin candidato")


# ------------------------------------------------------------------ mutaciones D-OR-4 (O20)
def cambiar_puesto(T, condicion):
    r, inf, s = T.con_sust("O20")
    derivadas = T.sucesoras(s["sesion_origen"])
    nuevo = elegir(T, s["puesto"], condicion)
    for e in T.filas_de(derivadas, s["puesto"]):
        e["exercise_id"] = str(nuevo)
    s["puesto"] = nuevo
    guardar_informe(r, inf)


def m_sin_registro(T):
    r, inf, s = T.con_sust("O20")
    inf["sustituciones"] = [x for x in inf["sustituciones"] if x is not s]
    guardar_informe(r, inf)


def m_cat(T):
    r, inf, s = T.con_sust("O20")
    s["regla"] = "SUST-CAT-1"
    guardar_informe(r, inf)


def m_motivo(T):
    r, inf, s = T.con_sust("O20")
    s["motivo"] = "catalogo_inactivo"
    guardar_informe(r, inf)


def m_mas_dificil(T):
    cambiar_puesto(T, lambda e, b: e["body_part_id"] == b["body_part_id"] and e["movement_pattern"] == b["movement_pattern"]
                   and int(e["difficulty_level"] or 0) > int(b["difficulty_level"] or 0) and e["impact_level"] == "BAJO"
                   and e["high_impact"] == "false")


def m_otra_zona(T):
    cambiar_puesto(T, lambda e, b: e["body_part_id"] != b["body_part_id"] and e["movement_pattern"] == b["movement_pattern"]
                   and e["difficulty_level"] == b["difficulty_level"] and e["impact_level"] == "BAJO"
                   and e["high_impact"] == "false")


def m_dosis(T):
    r, inf, s = T.con_sust("O20")
    for e in T.filas_de(T.sucesoras(s["sesion_origen"]), s["puesto"]):
        e["rest_seconds"] = "60"


def m_resto(T):
    r, inf, s = T.con_sust("O20")
    derivadas = T.sucesoras(s["sesion_origen"])
    primero = next(e for e in sorted([e for e in T.t["planned_workout_exercises"]
                                      if e["planned_workout_id"] == derivadas[0]], key=lambda e: int(e["exercise_order"]))
                   if e["exercise_id"] != str(s["puesto"]))
    for e in T.filas_de(derivadas, primero["exercise_id"]):
        e["rest_seconds"] = str(int(e["rest_seconds"]) + 30)


def m_sin_dolor(T):
    r, inf, s = T.con_sust("O20")
    derivadas = T.sucesoras(s["sesion_origen"])
    otro = next(e for e in sorted([e for e in T.t["planned_workout_exercises"]
                                   if e["planned_workout_id"] == derivadas[0]], key=lambda e: int(e["exercise_order"]))
                if e["exercise_id"] != str(s["puesto"]))
    ids_sesion = {e["exercise_id"] for e in T.t["planned_workout_exercises"] if e["planned_workout_id"] == derivadas[0]}
    nuevo = elegir(T, int(otro["exercise_id"]), lambda e, b: e["body_part_id"] == b["body_part_id"]
                   and e["movement_pattern"] == b["movement_pattern"] and e["difficulty_level"] == b["difficulty_level"]
                   and e["impact_level"] == b["impact_level"] and e["exercise_id"] not in ids_sesion)
    viejo = int(otro["exercise_id"])
    for e in T.filas_de(derivadas, viejo):
        e["exercise_id"] = str(nuevo)
    inf["sustituciones"].append(dict(s, quitado=viejo, puesto=nuevo, patron_quitado=None))
    guardar_informe(r, inf)


def m_no_observada(T):
    r, inf, s = T.con_sust("O20")
    otras = [int(x) for x in json.loads(json.dumps(inf.get("conservadas") or [])) if int(x) != int(s["sesion_origen"])]
    inf["sustituciones"].append(dict(s, sesion_origen=otras[0], quitado=99999, puesto=99998))
    guardar_informe(r, inf)


# ------------------------------------------------------------------ mutaciones D-OR-5 (O19)
def m_ajuste(clave, valor):
    def fn(T):
        def cambia(a):
            if valor is None:
                a.pop(clave, None)
            else:
                a[clave] = valor
        T.ajuste(cambia)
    return fn


CASOS = [
    ("P6-0", "O20", "A6_mantenimiento", None, "APROBADO", "sustitucion SUST-SEG-1 justificada"),
    ("N6-1", "O20", "A6_mantenimiento", m_sin_registro, "FALLO", "no esta registrada"),
    ("N6-2", "O20", "A6_mantenimiento", m_cat, "FALLO", "no esta registrada"),
    ("N6-3", "O20", "A6_mantenimiento", m_motivo, "FALLO", "que no es de dolor"),
    ("N6-4", "O20", "A6_mantenimiento", m_mas_dificil, "FALLO", "dificultad"),
    ("N6-5", "O20", "A6_mantenimiento", m_otra_zona, "FALLO", "otra zona"),
    ("N6-6", "O20", "A6_mantenimiento", m_dosis, "FALLO", "dosis"),
    ("N6-7", "O20", "A6_mantenimiento", m_resto, "FALLO", "el resto no se conserva"),
    ("N6-8", "O20", "A6_mantenimiento", m_sin_dolor, "FALLO", "no tiene dolor registrado"),
    ("N6-9", "O20", "A6_mantenimiento", m_no_observada, "FALLO", "no se observa"),
    ("P7-0", "O19", "A7_progresion", None, "APROBADO", "PROGRESION BLOQUEADA JUSTIFICADA"),
    ("P7-1", "O19", "A7_progresion", m_ajuste("progression_increase_pct", 7.14), "APROBADO",
     "PROGRESION BLOQUEADA JUSTIFICADA"),
    ("N7-1", "O19", "A7_progresion", m_ajuste("progression_increase_pct", 7.15), "FALLO", "no hubo paso ni bloqueo"),
    ("N7-2", "O19", "A7_progresion", m_ajuste("recovery_step_pct", 10.6), "FALLO", "no hubo paso ni bloqueo"),
    ("N7-3", "O19", "A7_progresion", m_ajuste("progression_increase_pct", 10.0), "FALLO", "no hubo paso ni bloqueo"),
    ("N7-4", "O19", "A7_progresion", m_ajuste("progression_increase_pct", None), "FALLO", "no hubo paso ni bloqueo"),
]
CLASE_A7 = {"P7-0": "PROGRESION_BLOQUEADA_JUSTIFICADA", "P7-1": "PROGRESION_BLOQUEADA_JUSTIFICADA"}


def main():
    perfiles, salida, bp2, bp1g, bp1p, rg, rp, sg, spp, rpg, rpp = sys.argv[1:12]
    os.makedirs(salida, exist_ok=True)
    filas, ok = [], True

    def anotar(prueba, esperado, obtenido, bien):
        nonlocal ok
        ok &= bien
        filas.append({"prueba": prueba, "esperado": esperado, "obtenido": obtenido, "resultado": "PASA" if bien else "NO PASA"})

    with tempfile.TemporaryDirectory() as tmp:
        for cod, pid, asp, mut, esp, frag in CASOS:
            c = os.path.join(tmp, cod, os.path.basename(bp2.rstrip("/")))
            shutil.copytree(bp2, c)
            if mut is not None:
                T = Copia(c)
                mut(T)
                T.guardar()
            r = correr(V15, perfiles, [c], os.path.join(tmp, cod, "v15"))[pid]
            estado = r["estados"][asp]
            texto = " | ".join(r["checks"][asp] + r["notas"][asp])
            bien = estado == esp and frag in texto and (cod not in CLASE_A7 or r.get("a7_clase") == CLASE_A7[cod])
            anotar(f"{cod} {pid} {asp}", f"{esp} + '{frag}'" + (f" + {CLASE_A7[cod]}" if cod in CLASE_A7 else ""),
                   f"{estado} {r.get('a7_clase', '') if asp.startswith('A7') else ''} "
                   f"[...{texto[max(0, texto.find(frag) - 90):texto.find(frag) + 70] if frag in texto else texto[:160]}...]",
                   bien)
        # I-1 / I-2: identidad con v1.4 fuera de los dos casos
        for cod, carpetas, excepciones in (("I-1", [bp2], {("O19", "A7_progresion"), ("O20", "A6_mantenimiento")}),
                                           ("I-2", [bp1g, bp1p], set())):
            a = correr(V14, perfiles, carpetas, os.path.join(tmp, cod, "v14"))
            b = correr(V15, perfiles, carpetas, os.path.join(tmp, cod, "v15"))
            dif = sorted((k, asp) for k in a for asp in a[k]["estados"]
                         if (a[k]["estados"][asp] != b[k]["estados"][asp] or a[k]["checks"][asp] != b[k]["checks"][asp])
                         and (k, asp) not in excepciones)
            cambio_esperado = all(a[k]["estados"][asp] != b[k]["estados"][asp] for k, asp in excepciones)
            anotar(f"{cod} identidad v1.5 = v1.4 salvo {sorted(excepciones) or 'nada'}",
                   "sin otras diferencias" + (" y las excepciones cambian" if excepciones else ""),
                   f"otras diferencias: {dif or 'ninguna'}; excepciones cambian: {cambio_esperado}",
                   not dif and cambio_esperado)
        # I-3: O_S, solo notas de D-OR-5
        a = correr(V14, perfiles, [sg, spp], os.path.join(tmp, "I3", "v14"))
        b = correr(V15, perfiles, [sg, spp], os.path.join(tmp, "I3", "v15"))
        malas, notas = [], []
        for k in a:
            if a[k]["estados"] != b[k]["estados"] or a[k]["checks"] != b[k]["checks"]:
                malas.append(k)
            for asp in a[k]["notas"]:
                for x in set(b[k]["notas"][asp]) - set(a[k]["notas"][asp]):
                    notas.append((k, asp, x))
                    if not (asp == "A7_progresion" and "PROGRESION BLOQUEADA JUSTIFICADA" in x):
                        malas.append(k)
        anotar("I-3 O_S: veredictos iguales; solo notas D-OR-5", "estados y comprobaciones iguales",
               f"perfiles con otra diferencia: {sorted(set(malas)) or 'ninguno'}; notas nuevas: "
               f"{sorted({(k, x.split(':')[0]) for k, _, x in notas})}", not malas)
        # L-1: las pruebas de v1.4 con v1.5
        P14 = modulo("pruebas_oraculo_v1_4.py")
        P14.V14 = V15
        sys.argv = ["x", perfiles, os.path.join(tmp, "L1"), rg, rp, sg, spp, rpg, rpp]
        buf = io.StringIO()
        with contextlib.redirect_stdout(buf):
            try:
                P14.main()
            except SystemExit:
                pass
        salida_l1 = buf.getvalue()
        no_pasan = [l.strip() for l in salida_l1.splitlines() if l.startswith("NO PASA")]
        # La identidad byte a byte de O_S cae por las notas de D-OR-5 (I-3); las dos filas que la agregan, con ella.
        admitidas = ("NO PASA  IDENTIDAD O_S", "NO PASA  identidad + R-1 de v1.2 ejecutadas con v1.3",
                     "NO PASA  pruebas de v1.3 (19 negativas, R-1, D1-D5) con v1.4")
        otras = [l for l in no_pasan if not l.startswith(admitidas)]
        pasan = sum(1 for l in salida_l1.splitlines() if l.startswith("PASA"))
        with open(os.path.join(salida, "L1_salida_pruebas_heredadas.txt"), "w", encoding="utf-8") as f:
            f.write(salida_l1)
        anotar("L-1 pruebas de v1.4 y heredadas (R-2, 19 negativas, R-1, D1-D5) con v1.5",
               "todas PASA salvo la identidad byte a byte de O_S (I-3)",
               f"{pasan} PASA; NO PASA fuera de la excepcion: {otras or 'ninguna'}; IDENTIDAD O_S: "
               f"{'NO PASA (esperado, I-3)' if any(l.startswith(admitidas[0]) for l in no_pasan) else 'PASA'}",
               not otras)
    with open(os.path.join(salida, "pruebas_oraculo_v1_5.csv"), "w", newline="", encoding="utf-8") as f:
        w = csv.DictWriter(f, fieldnames=list(filas[0]), lineterminator="\n")
        w.writeheader()
        w.writerows(filas)
    for x in filas:
        print(f"{x['resultado']:8} {x['prueba'][:62]:62} {x['obtenido'][:140]}")
    print("TODAS PASAN" if ok else "HAY PRUEBAS QUE NO PASAN")
    sys.exit(0 if ok else 1)


if __name__ == "__main__":
    main()
