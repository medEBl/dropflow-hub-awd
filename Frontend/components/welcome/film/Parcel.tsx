/** Le colis du film, en image fixe : il revient dans les sections pratiques. */
export default function Parcel({ className }: { className?: string }) {
  return (
    <svg viewBox="-60 -110 132 114" className={className} aria-hidden>
      <path d="M42 0 68-20v-84L42-86Z" fill="#b63f16" />
      <path d="M-56-86h98l26-18h-98Z" fill="#ffb27a" />
      <path d="M-16-86H2l26-18H10Z" fill="#ffe0c4" />
      <path d="M-56-86h98V0h-98Z" fill="#f97a38" />
      <path d="M-16-86H2v26h-18Z" fill="#ffe0c4" />
      <g transform="translate(-48 -49) scale(1.35)">
        <path d="M12 2.6c3.1 3.7 4.7 6.2 4.7 8.4a4.7 4.7 0 0 1-9.4 0c0-2.2 1.6-4.7 4.7-8.4Z" fill="#5e1f0a" />
        <path d="M2.5 18.6c2.4-2.2 4.4-2.2 6.4-.3s4.2 1.9 6.2 0 4-1.9 6.4.3" fill="none" stroke="#5e1f0a" strokeWidth="2.3" strokeLinecap="round" />
      </g>
    </svg>
  );
}
