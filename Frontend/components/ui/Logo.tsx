/** Logo DropFlow : une goutte portée par une ligne de flux. */
export function Mark() {
  return (
    <span className="df-logo__mark" aria-hidden>
      <svg viewBox="0 0 24 24" fill="none">
        <path d="M12 2.6c3.1 3.7 4.7 6.2 4.7 8.4a4.7 4.7 0 0 1-9.4 0c0-2.2 1.6-4.7 4.7-8.4Z" fill="#1d0d03" />
        <path d="M2.5 18.6c2.4-2.2 4.4-2.2 6.4-.3s4.2 1.9 6.2 0 4-1.9 6.4.3" stroke="#1d0d03" strokeWidth="2.3" strokeLinecap="round" />
      </svg>
    </span>
  );
}

export function Logo() {
  return (
    <span className="df-logo">
      <Mark />
      <span className="df-logo__word">
        Drop<b>Flow</b>
      </span>
    </span>
  );
}
