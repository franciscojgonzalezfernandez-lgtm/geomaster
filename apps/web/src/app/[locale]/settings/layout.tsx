import type { Metadata } from "next";

import { AppHeader } from "@/components/app-header";
import { ClientMessages } from "@/i18n/client-messages";

/** Signed-in settings pages are private: keep them out of search indexes. */
export const metadata: Metadata = { robots: { index: false, follow: false } };

export default function SettingsLayout({ children }: LayoutProps<"/[locale]/settings">) {
  return (
    <>
      <AppHeader />
      <main id="main" className="mx-auto w-full max-w-[1320px] flex-1 px-4 pt-6 pb-16 sm:px-6">
        <ClientMessages scope="settings">{children}</ClientMessages>
      </main>
    </>
  );
}
