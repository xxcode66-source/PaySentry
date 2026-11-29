"use client";

import { Suspense } from "react";
import { DashboardShell } from "@/components/dashboard/DashboardShell";

export default function DashboardPage() {
  return (
    <Suspense
      fallback={
        <div className="flex min-h-screen items-center justify-center text-sm text-[#77644d]">
          loading console…
        </div>
      }
    >
      <DashboardShell />
    </Suspense>
  );
}
