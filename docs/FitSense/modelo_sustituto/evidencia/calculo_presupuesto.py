# Uso: extraer docs/FitSense/evaluacion_integral_O/generacion_ia_real/evidencia/corridas/GRA_R{1,2}_{G,P}.tar.gz
# en subcarpetas de DIR (DIR/GRA_R1_G/GRA_R1_G/predicciones_metricas.csv, ...) y ejecutar: python3 -I calculo_presupuesto.py DIR
# Tarifas USD por millon (entrada, salida) tomadas de busqueda el 17/12/2026: VERIFICAR en las paginas oficiales.
import csv,glob,statistics as st,sys
rows=[]
for f in glob.glob(sys.argv[1]+"/*/*/predicciones_metricas.csv"):
    for r in csv.DictReader(open(f)):
        if r["tokens_entrada"] and r["estado"]=="MEDIDO": rows.append(r)
sel={"O01","O04","O05","O06","O07","O08","O13","O14","O19","O20"}
def stats(t):
    g=[r for r in rows if r["tipo"]==t]
    gs=[r for r in g if r["etiqueta"].split("/")[0] in sel]
    i=[int(r["tokens_entrada"]) for r in g]; o=[int(r["tokens_salida"]) for r in g]
    i2=[int(r["tokens_entrada"]) for r in gs]; o2=[int(r["tokens_salida"]) for r in gs]
    q=lambda x,p: sorted(x)[int(p*(len(x)-1))]
    print(f"{t}: n={len(g)} in mean={st.mean(i):.0f} p90={q(i,.9)} max={max(i)} | out mean={st.mean(o):.0f} p90={q(o,.9)} max={max(o)} || selec n={len(gs)} in mean={st.mean(i2) if i2 else 0:.0f} out mean={st.mean(o2) if o2 else 0:.0f}")
    return st.mean(i),st.mean(o),q(i,.9)
print(sorted(set(r["tipo"] for r in rows)))
gi,go,gp=stats("GENERACION"); 
tipos=[t for t in set(r["tipo"] for r in rows) if t!="GENERACION"]
ai,ao,ap=stats(tipos[0]) if tipos else (0,0,0)
T={"gpt-5-mini (historico, Replicate)":(0.25,2.00),"gpt-5.6-luna Replicate":(1.00,6.00),"gpt-5.6-luna OpenAI directa":(0.20,1.20),"gpt-5.6-terra OpenAI directa":(2.00,12.00),"gpt-4.1-mini Replicate":(0.40,1.60)}
NG,NA=15,6
print("\nPor ejecucion de 10 perfiles (15 gen + 6 adapt): central | salida x2 | cota (p90 entrada + 16000 salida)")
for k,(a,b) in T.items():
    c=NG*(gi*a+go*b)/1e6+NA*(ai*a+ao*b)/1e6
    c2=NG*(gi*a+2*go*b)/1e6+NA*(ai*a+2*ao*b)/1e6
    cota=(NG+NA)*(gp*a+16000*b)/1e6
    print(f"{k:36s} {c:6.2f} {c2:6.2f} {cota:6.2f}  | pareada x4: {4*c:6.2f} {4*c2:6.2f} {4*cota:6.2f}")
print("\nParticipantes, 12 semanas, 1.74 gen + 0.25 adapt por participante-semana: N=20/30/40 (central) y N=30 salida x2")
for k,(a,b) in T.items():
    pw=1.74*(gi*a+go*b)/1e6+0.25*(ai*a+ao*b)/1e6
    pw2=1.74*(gi*a+2*go*b)/1e6+0.25*(ai*a+2*ao*b)/1e6
    print(f"{k:36s} " + " ".join(f"{n*12*pw:7.1f}" for n in (20,30,40)) + f"   N30x2={30*12*pw2:6.1f}")
