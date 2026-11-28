import { Hero } from "@/components/landing/Hero";
import { Nav } from "@/components/landing/Nav";
import { BuiltOn, CTA, Features, HowItWorks, Problem, SDKSection } from "@/components/landing/Sections";
import { Footer } from "@/components/landing/Footer";
import { AuroraBackground } from "@/components/shared/AuroraBackground";

export default function LandingPage() {
  return (
    // overflow-x-clip: safety net so no landing element can ever force
    // horizontal scrolling on phones (the SDK code card's <pre> once did —
    // see the min-w-0 note in Sections.tsx). `clip` (unlike `hidden`) creates
    // no scroll container, so the fixed nav / aurora background are unaffected.
    <div className="relative overflow-x-clip">
      <AuroraBackground />
      <div className="relative">
        <Nav />
        <Hero />
        <Problem />
        <HowItWorks />
        <Features />
        <BuiltOn />
        <SDKSection />
        <CTA />
        <Footer />
      </div>
    </div>
  );
}
