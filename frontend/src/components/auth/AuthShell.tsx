import React from 'react';

interface AuthShellProps {
  children: React.ReactNode;
}

/** Moldura das telas públicas (login, cadastro, recuperação e redefinição de senha): fundo, cartão e marca. */
export default function AuthShell({ children }: AuthShellProps) {
  return (
    <div className="relative min-h-screen w-full flex items-center justify-center overflow-hidden bg-background text-on-surface select-none transition-colors duration-300">
      <div className="noise-overlay"></div>
      {/* Auth Card viewport spacer */}
      <main className="relative z-20 w-full max-w-[420px] px-8 py-12 flex flex-col justify-center gap-10 min-h-screen">
        {/* Brand Header */}
        <div className="flex flex-col items-center">
          <img
            src="/images/logo%20v2.webp"
            alt="Logo"
            className="w-32 max-w-[160px] md:max-w-[180px] h-auto object-contain mb-4"
          />
          <h1 className="font-serif text-4xl lg:text-5xl text-primary font-bold tracking-[0.25em] uppercase text-center leading-none">
            Chronicles
          </h1>
        </div>

        {children}
      </main>
    </div>
  );
}
