import type { Metadata } from "next";
import { getTranslations } from "next-intl/server";
import { Suspense } from "react";

import { Logo } from "@/components/ui/logo";
import { ui } from "@/components/ui/styles";
import { emailKind } from "@/lib/notifications";

import { UnsubscribeForm } from "./unsubscribe-form";

type SearchParams = Promise<{ token?: string | string[]; kind?: string | string[] }>;

export async function generateMetadata(): Promise<Metadata> {
  const t = await getTranslations("Unsubscribe");
  return { title: t("button"), robots: { index: false, follow: false }, referrer: "no-referrer" };
}

/**
 * Where the link in a notification lands, signed in or not (specs/notifications REQ-8). It asks before it
 * changes anything, because mail scanners open links.
 */
export default function UnsubscribePage({ searchParams }: { searchParams: SearchParams }) {
  return (
    <main id="main" className={`flex flex-1 items-center justify-center px-4 py-10 ${ui.paper}`}>
      <div className="flex w-full max-w-sm flex-col gap-6">
        <Logo />
        <div className={`${ui.card} p-6`}>
          <Suspense fallback={null}>
            <FormForToken searchParams={searchParams} />
          </Suspense>
        </div>
      </div>
    </main>
  );
}

async function FormForToken({ searchParams }: { searchParams: SearchParams }) {
  const { token, kind } = await searchParams;
  return <UnsubscribeForm token={typeof token === "string" ? token : ""} kind={emailKind(kind)} />;
}
