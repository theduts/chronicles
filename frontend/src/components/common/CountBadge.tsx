interface CountBadgeProps {
  count: number;
  /** true: badge em linha (ex.: título de seção); false: sobreposto no canto do ícone pai (que deve ser relative). */
  inline?: boolean;
  /** Texto para leitores de tela; o padrão descreve convites pendentes. */
  srLabel?: (n: number) => string;
}

/** Badge numérico: some com 0, mostra 1 a 9 e "9+" acima disso. */
export default function CountBadge({
  count,
  inline = false,
  srLabel = (n) => `${n} convites pendentes`,
}: CountBadgeProps) {
  if (!Number.isFinite(count) || count <= 0) return null;

  // Uma única classe de display por caso: `flex` e `inline-flex` juntos dependiam da ordem do CSS gerado.
  const positionClasses = inline ? 'inline-flex' : 'flex absolute -top-1 -right-1';

  return (
    <span
      className={`min-w-4 h-4 px-1 rounded-full bg-primary text-on-primary text-micro font-bold leading-none items-center justify-center ${positionClasses}`}
    >
      <span aria-hidden="true">{count > 9 ? '9+' : count}</span>
      <span className="sr-only">{srLabel(count)}</span>
    </span>
  );
}
