"use client";

import { useState } from "react";
import { Calculator } from "lucide-react";
import { money } from "./kit";

function Slider({ label, value, shown, min, max, step = 1, onChange }: { label: string; value: number; shown: string; min: number; max: number; step?: number; onChange: (n: number) => void }) {
  return (
    <label className="flex flex-col gap-2 text-[0.9375rem] font-semibold">
      <span className="flex justify-between gap-4">
        {label} <b>{shown}</b>
      </span>
      <input type="range" min={min} max={max} step={step} value={value} onChange={(e) => onChange(Number(e.target.value))} className="df-range" style={{ "--v": `${((value - min) / (max - min)) * 100}%` } as React.CSSProperties} />
    </label>
  );
}

/** Le vendeur choisit son prix : bénéfice par article et par mois. Sans `cost`, le prix de gros se règle aussi. */
export default function ProfitCalculator({ cost: fixedCost, currency = "TND" }: { cost?: number; currency?: string }) {
  const [freeCost, setFreeCost] = useState(45);
  const cost = fixedCost ?? freeCost;
  const [margin, setMargin] = useState(Math.ceil(cost * 0.75));
  const [sales, setSales] = useState(50);
  return (
    <section data-reveal className="df-card is--glow p-6 flex flex-col gap-5">
      <h2 className="df-h-s flex items-center gap-2.5">
        <Calculator className="w-5 h-5" style={{ color: "var(--df-accent)" }} /> Estimez votre bénéfice
      </h2>
      <div className="grid sm:grid-cols-2 gap-6">
        <div className="flex flex-col gap-5">
          {fixedCost === undefined && <Slider label="Prix du fournisseur" value={freeCost} shown={money(freeCost, currency)} min={5} max={200} onChange={setFreeCost} />}
          <Slider label="Votre prix de vente" value={cost + margin} shown={money(cost + margin, currency)} min={cost} max={Math.ceil(cost * 4) + 5} onChange={(price) => setMargin(price - cost)} />
          <Slider label="Ventes par mois" value={sales} shown={String(sales)} min={5} max={500} step={5} onChange={setSales} />
        </div>
        <div className="flex flex-col justify-center gap-1 rounded-2xl p-5 bg-[var(--df-accent-soft)]">
          <span className="df-small">Bénéfice estimé par mois</span>
          <span className="text-3xl font-extrabold tracking-tight">{money(margin * sales, currency)}</span>
          <span className="df-small">Soit {money(margin, currency)} par article, avant commission et publicité.</span>
        </div>
      </div>
    </section>
  );
}
