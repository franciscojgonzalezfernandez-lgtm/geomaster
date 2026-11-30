"use client";

import { useTranslations } from "next-intl";
import { useTransition } from "react";

import { useRouter } from "@/i18n/navigation";
import { authClient } from "@/lib/auth-client";

export function SignOutButton() {
  const t = useTranslations("Nav");
  const router = useRouter();
  const [pending, startTransition] = useTransition();
  return (
    <button
      type="button"
      disabled={pending}
      onClick={() =>
        startTransition(async () => {
          await authClient.signOut();
          router.replace("/signin");
          router.refresh();
        })
      }
      className="rounded-sm px-2 py-1 text-sm font-medium text-fg-2 underline-offset-4 hover:text-fg hover:underline"
    >
      {t("signOut")}
    </button>
  );
}
