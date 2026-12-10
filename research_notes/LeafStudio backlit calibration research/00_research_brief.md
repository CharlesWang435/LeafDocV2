# Research brief: calibrating a backlit leaf-imaging lightbox

Shared context for every researcher on this project. Read all of it before you start, then work on your own assigned subtopic only.

## Your role
You are a senior imaging scientist. You know radiometry, camera color science, flat-field correction and plant leaf optics. Write for a capable engineering student and for his professor, who will check the physics. Be precise and quantitative, and say plainly when something is uncertain.

## The system (facts; don't re-derive them)
- **LeafStudio** is a 3D-printed lightbox. White LED strips sit below an opal (diffusing) acrylic sheet. The lit window is 145 × 135 mm.
- A leaf is laid flat, and sometimes clamped, on top of the diffuser. An Android phone looks straight down from 142–172 mm above it. So the camera sees **light transmitted through the leaf**, plus the bare lit diffuser around it.
- The phones are any customer's phone: unknown model, often JPEG-only, sometimes RAW (DNG). The test phone is a CMF Phone 1. The LeafDoc app can lock ISO, shutter and white balance, and can save DNG where the phone allows it.
- **Current calibration** (`tools/leafcal/leafcal.py`, also ported to Kotlin in the app):
  1. Linearize the image (inverse sRGB curve; DNG is already linear).
  2. Find the window.
  3. Per channel, fit a smooth polynomial surface (degree 1, 2 or 4) to the bare diffuser around the leaf. This estimates the light underneath the leaf.
  4. Divide by that surface to get per-channel "transmittance" (bare diffuser = 1.0).
  5. Repeat 3 times, re-segmenting the leaf as the pixels with transmittance < 0.85.
  6. An optional blank (empty-box) frame can replace the fitted surface.
  7. The window size gives mm/px, from which it reports leaf area and length × width.
  8. QC flags: clipping > 2 % = FAIL; fit RMS > 3 % = WARN, > 8 % = FAIL; diffuser level < 0.12 = WARN; less than 8 % bare diffuser visible = WARN.
- **Measured unevenness of the empty box** (phone JPEG, after an LED strip was repaired):
  - Brightness slopes top to bottom from about 98 % to 80 %.
  - The bottom ~15 % of the window falls off sharply, to 45–60 %.
  - Core-region P5/P95 is 77–79 %.
  - Blue/green ratio drifts about 4 % across the window.
  - Two shots taken a minute apart had visibly different white balance.
- **The professor's challenge:** "If the white diffuser is the white-balance reference, why do pros use gray cards and ColorCheckers? Isn't the standard red, green and blue patches?"
  - Working answer: the diffuser gives flat-field and diagonal white-balance correction only. The tone curve needs a gray ramp or ND step wedge. Channel crosstalk needs colored patches and a 3×3 (or better) color correction matrix.
  - Because the box is backlit, the target must be **transmissive**: ND step wedge, colored gels, IT8.7/1 film. Verify or correct this answer.
- **Key physical concern to investigate:** a leaf is itself a strong diffuser and scatterer. It transmits roughly diffusely and reflects 40–50 % in the NIR and ~10 % in the visible. Lying directly on a backlit diffuser, it may:
  - reflect light back into the diffuser, which re-emits it (inter-reflection or adjacency glow around and under the leaf);
  - change the illumination it receives compared with what the bare diffuser shows;
  - make its "transmittance" depend on geometry (contact or gap, curl, thickness) and on the camera's viewing angle.
  The question is how these effects bias the fitted-surface flat field, the 0.85 segmentation threshold, area measurements, and comparisons with literature leaf transmittance (normally measured with integrating spheres).

## Hard constraints
- **Measuring gear: phones only.** There is no spectrometer and no lux meter. Every test and calibration method you recommend must work from phone photos, plus cheap physical references if needed.
- **Color target budget: under US$50 per box.** It must be off-the-shelf: gel swatch books, ND gels, printed transparencies, stacked filters and the like. Mention expensive gold standards (IT8.7/1, Stouffer wedges) only as references or for one-time characterization.
- **Deadline:** 2 boxes ship to customers around 2026-12-18. Separate "do now" from "later or research-grade".
- **Sources:** prefer peer-reviewed papers, standards (ISO, EMVA 1288, IES, CIE, ASTM), manufacturer technical notes (Rosco/Lee filter data, Stouffer, X-Rite/Calibrite, Imatest), and established plant-phenotyping literature. Check vendor marketing claims against independent sources. Give citations with URLs. Mark anything after 2024 as recent.

## What a great answer looks like
- It answers each key question directly, then gives the evidence.
- It gives numbers: expected error sizes, tolerances, thresholds, ΔE values, typical leaf optical properties, filter densities, costs.
- It gives concrete, step-by-step procedures LeafStudio could adopt, and says which of the current steps are wrong or risky and why.
- It separates established facts, reasonable inference, and open questions. When sources disagree, say so.
- It does not pad with general background the reader already has (the system description above).
