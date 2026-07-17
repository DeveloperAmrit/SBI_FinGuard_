import type { Metadata } from "next";
import "./globals.css";

export const metadata: Metadata = {
  title: "FinGuard Bank",
  description: "SBI FinGuard demo banking service",
};

export default function RootLayout({
  children,
}: {
  children: React.ReactNode;
}) {
  return (
    <html lang="en">
      <body>
        <div className="min-h-screen">
          <header className="bg-sbi-navy text-white">
            <div className="mx-auto max-w-4xl px-4 py-4 flex items-center justify-between">
              <div className="flex items-center gap-2">
                <span className="text-xl font-bold tracking-tight">FinGuard Bank</span>
                <span className="rounded bg-sbi-accent/30 px-2 py-0.5 text-xs">demo</span>
              </div>
              <nav className="text-sm space-x-4">
                <a className="hover:underline" href="/">Login</a>
                <a className="hover:underline" href="/admin">Admin</a>
              </nav>
            </div>
          </header>
          <main className="mx-auto max-w-4xl px-4 py-8">{children}</main>
        </div>
      </body>
    </html>
  );
}
