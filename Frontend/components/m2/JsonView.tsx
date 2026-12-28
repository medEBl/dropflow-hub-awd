/** JSON indenté et coloré, sur fond sombre. Le texte passe par React : rien n'est injecté en HTML. */
const TOKEN = /("(?:\\.|[^"\\])*")(\s*:)?|\b(true|false|null)\b|-?\d+(?:\.\d+)?(?:[eE][+-]?\d+)?/g;

export default function JsonView({ value, className = "" }: { value: unknown; className?: string }) {
  const source = JSON.stringify(value, null, 2) ?? "";
  const parts: React.ReactNode[] = [];
  let last = 0;
  Array.from(source.matchAll(TOKEN)).forEach((match) => {
    const at = match.index ?? 0;
    parts.push(source.slice(last, at));
    const kind = match[1] ? (match[2] ? "key" : "string") : match[3] ? "atom" : "number";
    parts.push(
      <span key={at} className={`df-json__${kind}`}>
        {match[1] ?? match[0]}
      </span>,
      match[2] ?? ""
    );
    last = at + match[0].length;
  });
  parts.push(source.slice(last));
  return <pre className={`df-json df-scroll ${className}`}>{parts}</pre>;
}
