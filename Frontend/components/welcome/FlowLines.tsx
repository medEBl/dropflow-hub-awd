const PATHS = [
  "M-40 210 C 220 90, 420 330, 700 200 S 1180 80, 1480 220",
  "M-40 290 C 260 190, 460 400, 760 280 S 1200 190, 1480 310",
  "M-40 370 C 240 300, 520 460, 800 360 S 1160 290, 1480 400",
];

/** Le motif de la marque : trois courants, et des colis qui les suivent. */
export default function FlowLines() {
  return (
    <svg className="df-lines" viewBox="0 0 1440 520" preserveAspectRatio="xMidYMid slice" aria-hidden>
      <defs>
        <linearGradient id="df-lines" x1="0" x2="1">
          <stop offset="0" stopColor="#ff9440" stopOpacity="0" />
          <stop offset="0.35" stopColor="#ff7a2f" />
          <stop offset="0.7" stopColor="#ff5470" />
          <stop offset="1" stopColor="#ff5470" stopOpacity="0" />
        </linearGradient>
      </defs>
      {PATHS.map((d, i) => (
        <g key={d} style={{ "--i": i } as React.CSSProperties}>
          <path d={d} pathLength={1} stroke="url(#df-lines)" />
          <circle r={5} style={{ offsetPath: `path("${d}")` }} />
          <circle r={3.5} style={{ offsetPath: `path("${d}")`, animationDelay: `${i * -2.1 - 4.5}s` }} />
        </g>
      ))}
    </svg>
  );
}
