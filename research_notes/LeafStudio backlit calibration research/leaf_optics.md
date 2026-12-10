# Leaf optics and how they bias LeafStudio backlit "transmittance"

Scope: how the leaf's own scattering, reflection and diffuse transmission bias a measurement made by photographing a leaf lying on a backlit opal diffuser from above. The flat field is fitted to the surrounding bare diffuser, and the leaf is segmented at T < 0.85.

Source caveat (read first): several key primary PDFs could not be machine-read in this session. These include Jacquemoud & Ustin's leaf-optics review, the Bousquet/Jacquemoud BTDF paper and Gates 1965. Some cited facts therefore come from abstracts or search-result excerpts of those sources, and are marked "(excerpt)". All radiometric modelling numbers (gain factors, halo size, area bias) are my own first-order calculations. They are labelled as Inferences and are not taken from the literature. They should be checked with the phone-only tests listed in the last section.

---

## Q1. Typical leaf optical properties (visible, camera R/G/B bands, NIR) and what drives them

### Takeaway
A healthy green leaf absorbs about 90 % of red and blue light and about 70–80 % of green light. That leaves R + T of roughly 0.1 in the R and B camera bands and about 0.2–0.3 in G. In the NIR it absorbs ≤ 10 % and splits the rest roughly half reflected and half transmitted. Transmission is close to Lambertian; reflection is not. Chlorosis, thinness and low chlorophyll raise both visible R and visible T, and those are exactly the leaves for which the backlit biases below become large.

### Cited Findings
- An ordinary leaf absorbs about 90 % of red and blue light and about 70–80 % of green light (Terashima, University of Tokyo Q&A) — [U-Tokyo feature](https://www.u-tokyo.ac.jp/focus/en/features/z1304_00243.html). Green light and leaf absorptance (Terashima et al. line of work, J. Plant Res.) — [Springer s10265-017-0910-z](https://link.springer.com/10.1007/s10265-017-0910-z) (excerpt).
- Chlorophyll absorption covers the whole 400–750 nm range, with a minimum at ~550 nm. That minimum causes the green reflectance (and transmittance) peak. Absorption drops to nearly zero in the NIR, apart from the water bands — [Jacquemoud & Ustin, Leaf optics (BU-hosted PDF)](https://sites.bu.edu/cliveg/files/2023/10/leaf-optics-jacquemoud-ustin.pdf) (excerpt).
- In the NIR, leaves reflect roughly half the incident light (700–1000 nm) and generally absorb ≤ 10 %. The rest is transmitted, giving R ≈ T ≈ 0.45–0.5 — [Gates et al. 1965, Appl. Opt.](https://forestwatch.sr.unh.edu/pdfs/Gatesetal_1965.pdf) (excerpt); [Jacquemoud & Baret 1990, PROSPECT](https://www.ipgp.fr/~jacquemoud/publications/jacquemoud1990.pdf) (excerpt).
- Hemispherical R and T are normally measured with integrating-sphere spectrophotometers, and absorptance is derived as A = 1 − R − T — [Jacquemoud & Ustin 2001 review](https://www.ipgp.fr/~jacquemoud/publications/jacquemoud2001a.pdf) (excerpt).
- PROSPECT models 400–2500 nm leaf R and T from a structure parameter N (number of compact layers), chlorophyll a+b, water and dry matter. It was designed with few parameters so that it can be inverted — [Jacquemoud & Baret 1990](https://www.ipgp.fr/~jacquemoud/publications/jacquemoud1990.pdf). The LOPEX93 database (JRC) holds the reference spectra used to calibrate it — [LOPEX93 description](https://www.slideshare.net/slideshow/lopex-db-structurev3/40175082).
- Chlorosis raises visible reflectance **and** transmittance — [Jacquemoud & Ustin review](https://www.ipgp.fr/~jacquemoud/publications/jacquemoud2001a.pdf) (excerpt).
- Across 26 species from open to shaded habitats, leaf thickness and specific leaf mass varied about 10-fold, but optical properties were "strikingly similar". NIR reflectance and internal scattering correlated with thickness (r² > 0.65) — [Knapp & Carter 1998, Am. J. Bot. 85:940](https://lternet.edu/biblio/variability-in-leaf-optical-properties-among-26-species-from-a-broad-range-of-habitats) (abstract).
- In contrast, Gausman & Allen (30 species; 550, 650 and 850 nm) found the Kubelka–Munk-type scattering coefficient **not** correlated with leaf thickness. It was higher in complex dorsiventral leaves (oleander, orange) than in simple dorsiventral or monocot (corn, sugarcane) leaves — [Gausman & Allen 1973, Plant Physiol. 52:57](https://pmc.ncbi.nlm.nih.gov/articles/PMC366438). *These two findings conflict on thickness versus scattering.*
- Evergreen leaves (thick walls, compact cells) have lower NIR and SWIR reflectance than deciduous leaves — [Jacquemoud & Ustin review](https://www.ipgp.fr/~jacquemoud/publications/jacquemoud2001a.pdf) (excerpt).
- Leaf transmittance is close to Lambertian, while reflectance depends on the incidence angle (non-Lambertian, with a specular part from a cuticle that is not optically smooth). Directional transmission data are scarce — [RIT DIRS leaf BSDF project](https://www.rit.edu/dirs/research/deciduous-broad-leaf-bidirectional-scattering-distribution-function-bsdf); [Bousquet, Lachérade, Jacquemoud & Moya 2005, leaf BRDF/BTDF 500–880 nm](https://www.ipgp.fr/~jacquemoud/publications/bousquet2005b.pdf) (excerpts).
- Internal scattering in stacked mesophyll lengthens the light path and raises visible absorptance, making whole leaves behave almost as "grey bodies" across PAR — [Terashima-group results summarised in J. Plant Res.](https://link.springer.com/10.1007/s10265-017-0910-z) (excerpt).

### Inferences
- **Working values for the camera bands of a healthy, mid-green dicot leaf.** These are my PROSPECT-style estimates, consistent with the absorptance figures above but not copied from a table:

  | band | R (each face) | T (hemispherical) | A |
  |---|---|---|---|
  | camera B (~450 nm) | 0.04–0.07 | 0.01–0.04 | ~0.90 |
  | camera G (~540 nm) | 0.10–0.18 | 0.08–0.20 | 0.70–0.80 |
  | camera R (~610–650 nm) | 0.05–0.09 | 0.02–0.08 | ~0.88 |
  | NIR (750–1000 nm) | 0.40–0.50 | 0.40–0.50 | ≤ 0.1 |

  Pale, young or chlorotic leaves can reach visible R ≈ 0.2–0.3 and T ≈ 0.3–0.6. Phone R-band filters extend past 650 nm into the steep 680–700 nm red edge, so camera "R" transmittance is very sensitive to the phone's spectral response. The same leaf will read different R-band T on different phones.
- **The abaxial (lower) face usually reflects more than the adaxial face** because of the spongy mesophyll and hairs. In LeafStudio the abaxial face normally sits on the diffuser, so the higher of the two reflectances drives the inter-reflection term in Q2.
- **NIR is mostly irrelevant here.** Phosphor-white LEDs emit almost nothing above ~750 nm, and phone cameras have IR-cut filters. The 40–50 % NIR reflectance in the brief therefore matters only if the LEDs or camera leak NIR. The relevant leaf reflectance is the visible ~0.05–0.18. This is engineering inference; confirm against the LED strip datasheet.

### Gaps
- I could not extract tabulated LOPEX/PROSPECT values at the exact phone band centres. The table above is an inference, not a citation. Running PROSPECT-D (open-source; R package `prospect` or Python `prosail`) with N = 1.5, Cab = 20–60 µg/cm² and Cw = 0.01 cm, then convolving with a generic phone RGB response, would give defensible numbers.
- No source found that gives adaxial versus abaxial R in the visible for a range of species.

---

## Q2. Inter-reflection between the leaf and the opal diffuser ("adjacency", light-trapping gain)

### Takeaway
The leaf sends R_L of the light reaching it back into the diffuser and LED cavity. A fraction R_D of that is re-emitted upward, so the leaf sees more light than the bare diffuser shows. For a leaf much larger than the lateral spread of the recycled light, T_app = T·1/(1 − R_L·R_D). With visible R_L ≈ 0.05–0.18 and opal/cavity R_D ≈ 0.5–0.8, the gain is about **+3 % to +15 % relative**, being largest in G and for pale leaves. The fitted bare-diffuser surface cannot see this excess, because it occurs only under and just around the leaf. So it is a systematic **over-estimate** of T. Part of the recycled light also leaks out as a halo of the order of 1–3 % in the bare diffuser next to the leaf, and this contaminates the fit.

### Cited Findings
- The integrating-sphere community calls the equivalent effect **substitution error**: putting a sample in a port changes the sphere's multiple-reflection throughput. This is a known systematic error that requires correction standards or a comparison (double-beam) method. A study building diffuse-light leaf instruments had to develop standards specifically to correct it — search excerpt attributed to [par.nsf.gov 10332774](https://par.nsf.gov/servlets/purl/10332774) (attribution from search snippet; not verified in full text).
- Port and edge loss in integrating-sphere work is small for comparisons between samples with similar optical properties. It can reach several percent for dissimilar samples (diffuse versus specular) — [NIST, analytical evaluation and correction of port-loss error](https://www.nist.gov/publications/analytical-evaluation-and-correction-port-loss-error-integrating-sphere-reflectometers) (excerpt).
- For scattering slabs, light leaving through the sample's lateral edges, or missing the ports, causes transmittance and reflectance errors (**recent, 2026 preprint**) — [arXiv preprint on integrating-sphere errors for high-albedo scattering media](https://arxiv.org/pdf/2610.32403) (excerpt; not peer reviewed).
- Backlight engineering uses the same multiple-reflection ("recycling") physics deliberately. Every bounce in the cavity incurs the reflector loss, and a Lambertian, lower-transmission diffuser maximises recycling and uniformity — [US RE40355 family](https://image-ppubs.uspto.gov/dirsearch-public/print/downloadPdf/RE40355); [US 8848132 hollow backlight](https://image-ppubs.uspto.gov/dirsearch-public/print/downloadPdf/8848132).
- 3 mm white/opal acrylic transmits roughly 21–67 % depending on grade (Evonik ACRYLITE table). One retail 3 mm opal cast sheet is listed at 32 %. Because white sheet is translucent, its apparent reflectance depends on what is behind it — [ACRYLITE light transmission and reflectance tech note](https://piedmontplastics.com/resources/literatures/acrylite-light-transmission-and-reflectance-technical-information); [plasticsheetsshop listing](https://plasticsheetsshop.co.uk/?p=2035) (retail, unverified).

### Inferences
- **First-order model** (Lambertian surfaces, leaf large compared with the lateral spread of recycled light):
  - Let M₀ be the upward exitance of the bare diffuser, and R_D the effective reflectance of the diffuser plus LED cavity as seen from above. For opal PMMA, absorption is small, so R_D ≈ 1 − T_diffuser plus the cavity return. For T_diffuser = 0.3–0.6 this gives R_D ≈ 0.4–0.7 from the sheet alone, and plausibly 0.5–0.8 with a white cavity.
  - Irradiance on the leaf underside: E = M₀ / (1 − R_L·R_D).
  - Camera signal over the leaf, divided by the bare-diffuser fit: **T_app = T / (1 − R_L·R_D)**.
- **Typical sizes** of the factor 1/(1 − R_L·R_D):

  | case | R_L | R_D = 0.5 | R_D = 0.8 |
  |---|---|---|---|
  | B / R band, green leaf | 0.06 | 1.031 | 1.051 |
  | G band, green leaf | 0.15 | 1.081 | 1.136 |
  | pale or chlorotic leaf | 0.25 | 1.143 | 1.250 |
  | (NIR, if present) | 0.45 | 1.29 | 1.56 |

  For a green leaf the absolute error is small (G: T = 0.12 reads 0.13–0.136). Relative error is 3–14 %, and it is **band-dependent**, so it also biases colour ratios and greenness indices: G is inflated more than R or B. For a pale leaf (T = 0.6, R = 0.25) T reads 0.69–0.75, which pushes it toward the 0.85 threshold (see Q5).
- **Finite leaf, lateral spread.** Recycled light spreads sideways over a distance set by the diffuser thickness (~3 mm in the sheet) and, if the cavity contributes, by the cavity depth (tens of mm). This has three consequences.
  1. Small leaves, or leaves narrower than this spread, get less than the full gain, so the bias depends on leaf size.
  2. Part of the returned light emerges from bare diffuser near the leaf edge as a **halo**. With roughly half the recycled light escaping outside the leaf, a halo of order ½·R_L·R_D ≈ 1–5 % (visible) within a few mm to a few cm of the margin is expected.
  3. The global cavity level rises slightly in proportion to the covered area fraction.
- **Effect on the fitted surface.** A degree-1/2/4 polynomial fitted to bare pixels sees the halo as a local bump that it cannot follow. It either ignores it, leaving bare pixels near the leaf reading 1.01–1.05, or bends to it, raising the under-leaf estimate and partly cancelling the gain. Either way the result depends on leaf shape and size. The fit RMS QC (3 % warn) may be tripped by the halo itself on a pale leaf, which is a useful diagnostic.
- **Fitted surface versus blank frame.** A blank (empty-box) frame contains *neither* the halo nor the global cavity rise, so blank-frame normalisation over-estimates T by the full local gain plus any exposure or white-balance drift. The in-frame fit absorbs the global rise but not the local gain. A hybrid fixes most of this: take the *shape* from the blank frame and the *level and colour* from a low-order (degree 0–1) fit of the in-frame/blank ratio over bare diffuser well away from the leaf. That leaves the local gain as the remaining, model-correctable term.
- **Correction formula** if R_L and R_D are known: T ≈ T_app·(1 − R_L·R_D). R_L is not measured by the box, but for a green leaf in the visible R_L ≈ T is roughly true within a factor of ~2. A crude self-consistent correction is therefore T ≈ T_app·(1 − k·T_app·R_D) with k ≈ 1. This is a heuristic, not from the literature, and should be validated as described in the last section.

### Gaps
- No peer-reviewed paper was found that quantifies the leaf-on-backlit-diffuser adjacency gain directly. The model above is first-principles only.
- The real R_D of the LeafStudio diffuser stack, and the lateral spread function of its recycling, are unknown. Both are measurable with the phone-only "black versus white card halo" test below.

---

## Q3. How box "transmittance" relates to integrating-sphere hemispherical T, and to SPAD, clip and scanner devices

### Takeaway
Two things are true at once. The LeafStudio number is a **diffuse-in, near-normal-radiance-out** quantity in a broadband camera band. If the leaf transmits Lambertian-ly it equals the **diffuse-hemispherical** transmittance (diffuse illumination), not the directional-hemispherical T (collimated, normal incidence) that integrating-sphere papers and PROSPECT report. Diffuse illumination gives slightly lower T and higher R than normal incidence: a few percent in PAR. On top of that the box adds the inter-reflection gain from Q2 and the top-side stray term from Q4. There is no published conversion factor. Expect agreement with sphere data at the ±10–20 % relative level at best, unless the box is characterised.

### Cited Findings
- Sunflower (*Helianthus annuus*) leaves measured under diffuse light reflected 5–10 % more and transmitted a few percent less 400–700 nm light than under direct light — search excerpt attributed to [par.nsf.gov 10332774](https://par.nsf.gov/servlets/purl/10332774) (unverified in full text; relative versus absolute % not confirmed).
- Most laboratory leaf data are directional-hemispherical. Bidirectional data are a stopgap and are not equivalent — [Jacquemoud & Ustin 2001](https://www.ipgp.fr/~jacquemoud/publications/jacquemoud2001a.pdf) (excerpt).
- Different integrating-sphere methods for the same leaves disagree. External (port) R+T methods matched the internal method for birch but over-estimated absorptance for conifer needles. A bidirectional-reflectance method over-estimated PAR absorptance, most strongly in birch — [Olascoaga et al. 2016, Tree Physiol. 36:368](https://pmc.ncbi.nlm.nih.gov/articles/PMC4885943).
- SPAD-502 measures transmittance at ~650 nm (chlorophyll) and ~940 nm (non-chlorophyll reference) and outputs SPAD ≈ k·log(T₉₄₀/T₆₅₀) + C with empirical constants. Readings are relative and need species-specific calibration to chlorophyll — [US 7746452 B2](https://patents.google.com/patent/US7746452B2/en); [Ling et al. 2011, SPAD in Arabidopsis](https://pubmed.ncbi.nlm.nih.gov/21188527/).
- Transmittance-based chlorophyll readings are biased by the **sieve effect** (light passing between chloroplasts, giving higher T than a homogeneous sample) and the **detour effect** (scattering lengthens the path, giving more absorption). Vein fraction and leaf flatness also shift readings — [Brown et al. 2022, Agric. For. Meteorol., chlorophyll meters vs transmittance spectroscopy](https://eprints.soton.ac.uk/467917/1/1_s2.0_S0168192322002489_main.pdf) (excerpt); [Uddling et al. 2007 cited therein].
- Full-spectrum transmittance spectroscopy outperformed two-band chlorophyll meters, suggesting the meters miss useful blue and green information — [Brown et al. 2022](https://eprints.soton.ac.uk/467917) (excerpt).
- Whole-leaf transmittance plus reflectance imaging exists as a research instrument (HyperART line scanner) — [Bergsträsser et al. 2015, Plant Methods](https://link.springer.com/article/10.1186/s13007-015-0043-0) (excerpt). Using both transmittance and reflectance images improved camera-based chlorophyll estimates (R² > 0.97 in lettuce) — [Optical method for estimating chlorophyll, PMC5855050](https://www.ncbi.nlm.nih.gov/pmc/articles/PMC5855050/) (excerpt).

### Inferences
- **Treat LeafStudio T as an index, calibrated per species against SPAD or extracted chlorophyll, exactly as SPAD itself is.** Do not report it as "transmittance comparable to literature" without a box-specific correction. A log-ratio like log(T_R/T_G), analogous to SPAD's log(T₉₄₀/T₆₅₀), cancels part of the common multiplicative biases. It does not cancel the band-dependent inter-reflection gain.
- Clip meters use small apertures and collimated LEDs, while LeafStudio uses an extended diffuse source and a camera. Sieve and detour effects behave differently under diffuse illumination (longer mean path), so readings from the two instruments are not expected to be linearly interchangeable.
- Flatbed transmission scanners (film-scanning lids) have a similar geometry: a diffuse lamp, a leaf on glass, and a near-normal sensor. They should suffer similar inter-reflection gain, but I found no paper quantifying it.

### Gaps
- No published conversion factor between camera-on-lightbox leaf T and sphere T was found.
- No flatbed-scanner leaf-transmittance calibration paper was found.

---

## Q4. Geometry: air gap versus contact, curl, veins and midrib, cuticle glare, viewing angle

### Takeaway
Under an extended Lambertian source, the leaf's illumination hardly depends on small gaps (millimetres), but the inter-reflection gain does. A gap spreads the recycled light, lowering the local gain and widening the halo. The largest and most overlooked bias is **top-side illumination**. Light from the bare diffuser bounces off the lid, walls and phone and reaches the leaf's upper surface, which reflects R_top ≈ 0.05–0.15 of it straight into the camera. That adds an offset which can be comparable to the true red- or blue-band T. Oblique viewing (up to ~30–35° at the window corners) causes few-percent field-dependent bias if the diffuser and the leaf have different angular emission profiles.

### Cited Findings
- Leaf reflectance has a specular component that depends on incidence angle, because the cuticle is not optically smooth. Transmittance is near-Lambertian — [RIT leaf BSDF project](https://www.rit.edu/dirs/research/deciduous-broad-leaf-bidirectional-scattering-distribution-function-bsdf); [Bousquet et al. 2005](https://www.ipgp.fr/~jacquemoud/publications/bousquet2005b.pdf) (excerpts).
- Vein proportion and leaf flatness change transmittance-based chlorophyll readings — [Brown et al. 2022 (citing Uddling et al. 2007)](https://eprints.soton.ac.uk/467917/1/1_s2.0_S0168192322002489_main.pdf) (excerpt).
- Uniform illumination is a stated prerequisite for image-based chlorophyll quantification — [GreenLeafVI / Leiden repository](https://scholarlypublications.universiteitleiden.nl/access/item%3A4287693/view) (excerpt).

### Inferences
- **Top-side stray light: likely the biggest single bias for dark bands.** The bare diffuser lights the box interior. If the lid interior is white or light grey, it irradiates the leaf top with some fraction f of M₀; plausibly f ≈ 0.1–0.4 for a white interior, < 0.02 for matte black. The camera then sees T + R_top·f.
  - Example: R band, R_top = 0.06, f = 0.3 gives an offset of 0.018 on a true T of ~0.03–0.05, a **35–60 % over-read**.
  - G band adds ~0.03 to T ≈ 0.12, about a 25 % over-read.
  - A glass or acrylic clamping plate adds Fresnel reflections (~4 % per surface) of the bare diffuser back down onto the leaf top, and also re-reflects leaf light.
  - The phone body and lens bezel directly above can be a bright specular source in the cuticle's mirror direction near the image centre.
- **Air gap versus contact.**
  - Illuminance from a large Lambertian plane is nearly independent of height, so a 1–5 mm gap barely changes the direct illumination. It does lower the window-edge illumination for leaves near the border.
  - A gap removes optical contact. A wet or waxy leaf pressed onto smooth acrylic may partly couple, removing a ~4 % air-interface reflection and raising T locally (patchy). Clamped versus unclamped leaves may differ by a few percent.
  - A gap also changes the recycling spread. Larger gaps mean lower local gain and a wider, weaker halo.
- **Curl and tilt.** Lambertian transmission means radiance barely changes with tilt, but projected area falls as cos θ (20° tilt gives a 6 % local area loss). Raised edges also move out of the focal plane and change mm/px slightly. At 142–172 mm working distance, a 5 mm height change alters scale by ~3–3.5 %, so area changes by ~6–7 % for that region.
- **Veins and midrib.** They are thicker but have little mesophyll or chlorophyll. In transmission, minor veins often look brighter or greener and the thick midrib darker. They inflate the variance of per-leaf T and should be masked, or reported separately, for chlorophyll indices.
- **Viewing angle.**
  - The window half-diagonal is ~99 mm, so corner rays are at atan(99/142) ≈ 35° (at 142 mm) or ≈ 30° (at 172 mm).
  - Vignetting and cos⁴ fall-off cancel in the ratio, because leaf and diffuser share the pixel.
  - What does *not* cancel is any difference between the diffuser's angular radiance profile D(θ) and the leaf's (near-Lambertian) transmitted profile. Opal PMMA is near-Lambertian, but if it is even 5–10 % off Lambertian at 30–35° (plausible for higher-transmission grades), leaf T at the corners is biased by that amount relative to the centre.
  - The cuticle specular term is also angle-dependent. This is testable by moving one sample around the field.

### Gaps
- No measured BTDF or BRDF for opal acrylic grades found. No value of f for the LeafStudio interior; it must be measured (test below).

---

## Q5. Leaf edge or penumbra, segmentation at 0.85, area accuracy, pale leaves

### Takeaway
A fixed 0.85 threshold is asymmetric. For a dark leaf (T ≈ 0.1) it sits above the 50 % edge point, so it slightly *over*-segments, adding a band of about 1 blur-σ around the perimeter (typically < 1 % of area). For pale leaves (T ≥ 0.75) it moves inside the edge and under-segments. For T_app ≥ 0.85 (thin, chlorotic or very pale tissue, which the inter-reflection gain pushes upward) whole regions vanish. Segmenting on the darkest band (B or R), or with an adaptive mid-level threshold, removes most of this.

### Cited Findings
- Image-based leaf methods need background normalisation and segmentation to remove background noise — [GreenLeafVI plugin work](https://scholarlypublications.universiteitleiden.nl/access/item%3A4287693/view) (excerpt).
- Scattering slabs lose light through their lateral edges (edge loss), which is relevant to thin margins — [arXiv 2026 preprint](https://arxiv.org/pdf/2610.32403) (excerpt; recent, not peer reviewed).

### Inferences
- **Edge model.** A blurred step from T_leaf to 1 has width set by the lens PSF, JPEG sharpening and sub-surface light at the margin (σ ≈ 1–2 px). The 0.85 contour lies at fraction p = (0.85 − T_leaf)/(1 − T_leaf) up the step. For a Gaussian edge the offset is z·σ with z = Φ⁻¹(p).
  - T_leaf = 0.1: p = 0.83, z ≈ +0.97σ (outward).
  - T_leaf = 0.75: p = 0.4, z ≈ −0.25σ (inward).
  - T_leaf = 0.80: p = 0.25, z ≈ −0.67σ.
- **Size of the area bias for a dark leaf.**
  - The phone field at ~150 mm is roughly 0.05–0.06 mm/px on a 4000-px sensor.
  - For a 60 × 40 mm elliptical leaf, A ≈ 1885 mm² and perimeter ≈ 159 mm. With σ ≈ 1.5 px ≈ 0.08 mm, ΔA ≈ 0.97 × 0.08 × 159 ≈ 12 mm², i.e. **+0.6 %**.
  - Halo, JPEG ringing and sharpening overshoot can locally push bare pixels above 1 or create dark rings, changing this by a similar amount. Narrow or serrated leaves (higher P/A) have proportionally larger bias.
- **Pale or thin leaves.** Inter-reflection gain (Q2) and top-side stray light (Q4) both raise T_app, so tissue with true T ≈ 0.75–0.8 can read above 0.85 and be dropped from the mask. This is a real failure mode for chlorotic lesions, young leaves, petals and skeletonised or insect-damaged tissue, and it biases disease-area fractions low.
- **Use the most absorbing band for segmentation.** In B (and R) a green leaf has T ≈ 0.02–0.08 even with the biases above, giving the largest leaf/background contrast. For an adaptive threshold, use the midpoint between the leaf-mode T and 1 (or Otsu on min(R,G,B)), then hole-fill. Keep the 0.85 G-band rule only as a fallback.

### Gaps
- No literature measurement of margin penumbra width for leaves on a diffuser. Measure the edge-spread with the knife-edge test below.

---

## Q6. Recommended corrections and design choices (with phone-only tests)

### Takeaway
Do now (before the 2026-12-18 ship):
1. Make the box interior above the diffuser (lid, walls, phone mount underside) **matte black**.
2. Add an **opaque black patch** and a **neutral gel reference** to every frame or every session.
3. Segment on the darkest band with an adaptive threshold.
4. Report T as a box-calibrated index, not literature-comparable transmittance.

Later: characterise the adjacency kernel (black versus white card) and apply a model correction. Consider a thin neutral-density layer on top of the diffuser to suppress recycling.

### Cited Findings
- The integrating-sphere practice for substitution or adjacency effects is to measure with a reference of similar optical properties in the same position (comparison method), or to apply characterised corrections — [NIST port-loss paper](https://www.nist.gov/publications/analytical-evaluation-and-correction-port-loss-error-integrating-sphere-reflectometers) (excerpt); [par.nsf.gov 10332774](https://par.nsf.gov/servlets/purl/10332774) (excerpt).
- Leaf absorptance methods sometimes replace a black reference with the same sample painted black, to hold geometry constant — [Olascoaga et al. 2016](https://pmc.ncbi.nlm.nih.gov/articles/PMC4885943).
- Transmittance indices need empirical calibration against destructive chlorophyll (SPAD precedent) — [Ling et al. 2011](https://pubmed.ncbi.nlm.nih.gov/21188527/); [Brown et al. 2022](https://eprints.soton.ac.uk/467917).

### Inferences: corrections and design
- **Matte black interior (do now; cheap).** Black flocking paper or matte black paint on the lid, walls and phone mount underside cuts f from roughly 0.1–0.4 to < 0.02. This is the largest bias reduction available for R- and B-band T. A black ring or bezel around the phone lens hole does the same for the specular term.
- **Opaque black patch in frame (do now).** A small piece of black card, or aluminium foil blacked on top, gives the "T = 0" reading. Its apparent T equals the top-side stray-light floor (R_black·f) plus camera flare and veiling glare. Subtract it, or flag a frame if it exceeds ~0.01. It also checks the linearisation and black level of JPEG files. Because an opaque card has the *top* reflectance of black card (~0.03–0.05) rather than of a leaf, it bounds the leaf top-side term only roughly. A white opaque card (paper on foil) gives R_white·f, from which f can be estimated.
- **Neutral reference with leaf-like reflectance (do now or later).** A Lee/Rosco ND 0.6 gel (nominal T ≈ 0.25) has low reflectance (~0.08, Fresnel only). Its box reading versus nominal checks the tone curve and flat field without much inter-reflection gain. Placing a sheet of thin white tracing paper *under* the same gel (paper raises R_L) and re-measuring the gel+paper combination, or comparing gel on black-masked versus open diffuser, makes the adjacency gain visible on a known sample.
- **Black mask around the leaf.** A black card with a cut-out slightly larger than the leaf removes the halo from the fit region and reduces global cavity recycling. But it also hides the bare diffuser the fit needs. Prefer a thin black *frame* at the window border, keeping a bare-diffuser annulus ≥ 10–15 mm around the leaf for the fit, and exclude a 3–5 mm band next to the leaf edge from the fit (halo zone).
- **Hybrid flat field.** Use the blank-frame shape × an in-frame low-order level/colour correction, with the halo band excluded. This fixes the measured 98→80 % slope and the 45–60 % bottom fall-off better than a degree-4 fit, and removes white-balance drift between shots (see brief).
- **Recycling suppression (later; design trade).** A neutral-density layer (ND gel, or grey-tinted acrylic) on top of the opal sheet attenuates the leaf-reflected light twice (down and back up). With T_ND = 0.5 the recycling term R_L·R_D becomes R_L·R_D·0.25, so the G-band gain drops from ~8–14 % to ~2–3.5 %. The cost is half the light (1 stop) and a slightly darker diffuser level; check against the QC rule "diffuser level < 0.12 = WARN". The same principle is used for contrast filters on displays. A glossy top surface adds its own Fresnel reflection, so a matte ND is preferable.
- **Spacer.** A 3–10 mm clear spacer (glass on standoffs) spreads recycled light, reducing local gain and turning it into a broad halo that the polynomial can absorb. The costs are added Fresnel reflections (~8 % for two surfaces), possible condensation, and slightly lower edge illumination. It is useful mainly if tests show the local gain is large.
- **Analytical correction.** T ≈ (T_app − T_black)·(1 − R_L·R_D), with R_D measured once per box design (test 3) and R_L ≈ T_app as a heuristic for green leaves in the visible. This is a research-grade step; validate before use.
- **Reporting.**
  - Store per-band T_app, the black-patch floor, and a flag when the leaf-median G-band T > 0.6 (pale leaf, where inter-reflection and threshold errors are large).
  - Mask veins and midrib, or report them separately.
  - Calibrate any chlorophyll index per species against SPAD or extraction.

### Inferences: phone-only tests (all use locked ISO, shutter and WB; DNG where possible)
1. **Stray-light floor (5 min).** Photograph black card, white card (paper backed by foil) and a leaf on the diffuser, with the lid as shipped and then with black paper taped inside the lid. The black-card apparent T gives the floor. (White − black)/(R_white − R_black) estimates f. The change in leaf R-band T between lid conditions is the top-side bias.
2. **Position or angle test (5 min).** Move one ND gel square (or a leaf) to the centre, each corner and the bottom fall-off zone. The spread of its apparent T is the residual flat-field and angular error. Target < 2 % relative.
3. **Adjacency kernel (15 min).** Place a 40 × 40 mm opaque *black* card, image it, then swap in an identical *white* card at the same spot. The ratio image of the bare diffuser (white/black), as a function of distance from the card edge, is the halo profile. Its integral, together with the card reflectances, gives R_D and the lateral spread. Expect a 1–5 % bump near the edge for the white card.
4. **Gain on a real leaf (10 min).**
   - Measure a leaf as normal.
   - Then lay a black card with a leaf-shaped cut-out (or black paper strips) tight around it, and re-measure.
   - Then put the leaf on a 5 mm clear spacer and re-measure.
   - Differences in G-band T between configurations bound the inter-reflection gain. Repeat abaxial-down versus adaxial-down.
5. **Area and threshold test (10 min).** Cut known shapes (a 50 × 50 mm square, measured with a ruler) from black card, a green gel (T ≈ 0.2–0.4) and a pale gel (T ≈ 0.7–0.8). The reported area error versus threshold and band shows the segmentation bias directly.
6. **Edge-spread (knife edge, 5 min).** A straight black-card edge on the diffuser gives the system edge-spread function (σ in px, sharpening overshoot) for that phone and JPEG pipeline.
7. **Repeatability.** Shoot ten frames of the same leaf with removal and re-placement in between, clamped and unclamped. The SD of per-band median T is the practical precision floor for comparing leaves.

### Gaps
- None of the corrections above has a published validation for a leaf-on-opal-lightbox geometry. The magnitudes are first-principles estimates bounded by the cited leaf R/T and opal-acrylic data. The tests above are designed to replace them with measured numbers for each box.
- No reliable datasheet value for the reflectance of the specific opal acrylic grade in LeafStudio. Test 3 is the phone-only substitute.
