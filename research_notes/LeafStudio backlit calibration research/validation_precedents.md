# Validation precedents and a phone-only validation and uncertainty plan for LeafStudio

Scope: how comparable leaf-area and transmission-imaging systems establish trust, and a concrete validation protocol, uncertainty budget and per-box acceptance test LeafStudio can run with phones and references costing under $50. Research done 2026-12-10. Items marked "recent" are from 2025 onward. Anything not backed by a fetched or searched source is in Inferences (my own reasoning, with the arithmetic shown) or Gaps.

---

## 1. Comparable systems: how they validate, and what accuracy they report

### Takeaway
The field standard is simple. Validate area against **printed or cut shapes of known area** (the LI-COR LI-3100C is itself calibrated on "verifiable shapes"), then compare against a reference instrument on real leaves using **Bland–Altman or ratio-to-truth with confidence intervals**. Good systems report about ±1–2 % area error on objects of 10 cm² or more, with errors rising sharply for small objects. Smartphone chlorophyll and transmission work is validated only by **correlation (R²) against SPAD or a spectrometer**, never by absolute transmittance. No comparable phone system claims traceable transmittance accuracy.

### Cited Findings
- **LI-COR LI-3100C (benchtop gold standard, now discontinued):**
  - Accuracy is about ±2 % at 10 cm² and ±10 % at 0.3 cm² at 1 mm² resolution, and about ±1 % at 10 cm² and ±5 % at 0.3 cm² at 0.1 mm² resolution.
  - LI-COR states this as "combined accuracy and precision at 99 % confidence", assuming correct calibration on verifiable shapes. Calibrating, and placing the leaf in the middle of the belt, improves accuracy.
  - The product is discontinued; only existing units are supported.
  - Sources: [LI-COR LI-3100C specs](https://licor.com/env/products/leaf-area/LI-3100C/specs); [bio.licor.com specs](https://bio.licor.com/env/products/leaf-area/LI-3100C/specs); [LI-3100C product page](https://licor.com/products/leaf-area/LI-3100C).
- **Leaf-IT (Android app; Schrader et al. 2017, *Ecology and Evolution*):**
  - Validation targets were 22 printed black shapes on white paper: 8 × 1 cm², 8 × 10 cm² and 6 × 100 cm².
  - Mean ratio to true area was 1.000 / 1.005 / 1.004 for the three size classes (10 repeats each).
  - Accuracy was 1.000 (95 % CI 0.996–1.005) for a leveled "optimized" phone and 1.001 (0.997–1.005) handheld, with the ruler ("set size") scale method.
  - The "reference object" scale method gave 0.990 (0.986–0.995) optimized and 0.999 (0.993–1.006) handheld.
  - The authors summarize this as under 0.5 % mean error with the set-size scale, under 1.5 % deviation with the reference-object scale, and about 2 % precision.
  - Source: [Schrader et al. 2017, PMC5696424](https://pmc.ncbi.nlm.nih.gov/articles/PMC5696424/).
- **Leaf-IT vs WinFOLIA (scanner) on 25 leaves of 18 species (1.88–115 cm²):**
  - Bland–Altman mean difference was +0.132 cm² (about +0.1 %); 95 % limits of agreement were −0.389 to +0.653 cm².
  - Per-leaf differences ranged from −3.6 % to +1.5 %; they were under 1 % for 19 of 25 leaves.
  - Damaged and compound leaves were not validated.
  - The authors advise keeping the object central and perpendicular, because objects near frame edges show more distortion. They give no number for this.
  - Source: [PMC5696424](https://pmc.ncbi.nlm.nih.gov/articles/PMC5696424/).
- **Petiole (smartphone app) vs LI-3100C, alfalfa, n = 20:**
  - Means were 61.56 ± 3.15 cm² (app) vs 61.65 ± 3.50 cm² (LI-3100C); the difference was not significant (P = 0.106).
  - This is small, single-crop evidence.
  - Source: [Kizildeniz 2022, dergipark](https://dergipark.org.tr/en/download/article-file/2668803).
- **Petiole: other evidence.**
  - A UFV thesis (2022) rated Petiole the most precise and usable of the field apps it tested. Source: [locus.ufv.br](https://locus.ufv.br/bitstreams/597bcafd-2691-4cbf-a886-487dfcf2f22a/download).
  - Calibration height has been studied as a factor affecting Petiole estimates. Source: [Bohrium listing](https://www.bohrium.com/paper-details/estimation-of-leaf-area-by-mobile-application-fast-and-accurate-method/812473135583461378-50787).
- **Easy Leaf Area (Easlon & Bloom 2014):**
  - It scales leaf pixels to a **red calibration square of known area**, so it needs no camera distance or focal length.
  - The authors report that camera-phone images were more accurate than ImageJ on flatbed-scanner images.
  - I could not retrieve the numeric accuracy table.
  - Sources: [DOAJ record](https://doaj.org/article/e0e82918293543b28c2b0d12dc8562c4); [BioOne](https://complete.bioone.org/journals/Applications-in-Plant-Sciences/volume-2/issue-7/apps.1400033/Easy-Leaf-Area--Automated-Digital-Image-Analysis-for-Rapid/10.3732/apps.1400033.full).
- **Other image-based leaf area systems vs the LI-3100:**
  - A pasture study found relative error below 7 %, with the largest error from the scanner route.
  - A handheld image-based device reported a maximum error of 0.455 % at a 400 mm working distance (valid 300–600 mm).
  - BioLeaf showed no significant divergence from the LI-3100 at any leaf size.
  - These are search-snippet level only; I did not open the full texts.
  - Sources: [agris pasture record](https://agris.fao.org/search/en/records/65df9fed7c7033e84bee95a3); [CAS handheld device record](https://katalog.lib.cas.cz/KNAV/EdsRecord/edsair,edsair.doi...........172cfe2637385490458b0ddcc31ac24f); [BioLeaf arXiv](https://arxiv.org/pdf/1609.08004).
- **Effect of flattening (Brassica napus):** average area errors were 12.12 % for a manual method, 5.63 % for stretching and 0.65 % for a splint (flattened) method. Flattening dominates the error for curled leaves. Source: search snippet from [Frontiers in Plant Science 2023](https://www.frontiersin.org/journals/plant-science/articles/10.3389/fpls.2023.1163700/pdf) (not fully verified).
- **Smartphone transmission and chlorophyll imaging:**
  - Corn contact imaging (Vesali et al. 2015) used light transmitted through the leaf into the phone camera. It reached R² = 0.72 (linear) and 0.88 (neural network) against SPAD-502 on an independent set. Source: [AGRIS](https://agris.fao.org/search/en/records/65df2b820f3e94b9e5d5d732).
  - A light-aided spectral-absorption method reached R² = 0.97 against SPAD-502. Source: [AGRIS](https://agris.fao.org/search/en/records/65dff5146eef00c2cea367ab).
  - A phone ambient-light-sensor device with a red LED, using transmitted light, reached r² = 0.907 against a spectrometer on 30 sorghum leaves. Source: [Pineda-Tobón et al., DYNA 2017](https://doaj.org/article/b466273fc2c24c8893113e3f7dbd199c).
  - All of these are validated by correlation against a reference meter, not by absolute transmittance accuracy.

### Inferences
- LeafStudio should claim what peers claim:
  - **area within about ±2 % on objects of 10 cm² or more**, validated on printed or cut shapes and reported as ratio-to-truth with a 95 % CI;
  - **relative** transmittance and color indices validated by repeatability and linearity, not "absolute leaf transmittance".
- Any chlorophyll claim needs a SPAD or extraction cross-calibration, which is out of scope before 2026-12-18.
- LeafStudio's scale method is the window itself: a fixed, known-size reference in the same plane as the leaf. That is analogous to Easy Leaf Area's red square and Leaf-IT's "reference object" method. Leaf-IT's data suggest the reference-object method carries roughly 1 % of bias risk, mainly from reference-edge detection.

### Gaps
- I could not retrieve Easy Leaf Area's numeric R² and error table, or Canopeo's and Leafscan's validation numbers. (Canopeo validates canopy-cover fraction, not leaf area, so it is a weak comparator.)
- I found no published validation of a **backlit** phone station (lightbox plus phone) that reports transmittance accuracy.

---

## 2. Cheap known-value references: shapes, ND gels, stacking

### Takeaway
- **Printed shapes:** a laser-printed black rectangle or disk on paper is the accepted area reference (Leaf-IT used exactly this).
  - For a backlit box it should be **opaque card**, or black toner on transparency film, cut or printed to a known size.
  - Its true size should be checked with a ruler or caliper, because printers scale by about 0.1–1 %.
- **ND gels:** nominal values are specified only as photometric Y transmission under a stated illuminant. Lee 209 is "50 %" under 3200 K tungsten; a retailer quotes 0.29 D (51.2 %) under illuminant C.
  - That gives about 1–2 percentage points of uncertainty on the nominal value, plus unknown per-channel (RGB) non-neutrality and batch variation.
  - Treat gels as a **linearity and consistency** reference, not an absolute standard.

### Cited Findings
- **Lee 209 (0.3 ND):** Y transmission 50 %, chromaticity x = 0.423, y = 0.404, "absorption 0.3", measured against a 3200 K tungsten source. No tolerance is stated. Price is £5.25 per half sheet (530 × 610 mm). Source: [Lee Filters Direct 209](https://leefiltersdirect.com/collections/lighting/products/209-3nd).
- A retailer quotes Lee 209 under 6774 K illuminant C as 0.29 density and 51.2 % transmission. The nominal value therefore depends on the illuminant, which implies the gel is not perfectly neutral. Source: [goknight Lee 209](https://goknight.com/lee-filters-209-0-3-nd-neutral-density-lighting-gel-roll/).
- **Rosco Cinegel 3402 (N.3):** retailers list 50 % transmission (one stop). I found no spectral-flatness data in the results. Sources: [B&H 3402 specs](https://www.bhphotovideo.com/c/product/44183-REG/Rosco_RS340211_3402_Filter_Rosco.html/specs); [filmandvideolighting](https://filmandvideolighting.com/rosco-cinegel-neutral-density-n-3-sheet-3402-gel-lighting-filter.html).
- The R package photobiologyFilters holds measured Lee filter spectra, but warns that the data may not match current production batches. Filters also age, which changes their spectral properties. Source: [photobiologyFilters on CRAN](https://cloud.r-project.org/web/packages/photobiologyFilters/photobiologyFilters.pdf).
- LI-COR's area-meter calibration relies on "verifiable shapes", the same principle as printed or cut shapes. Source: [LI-COR specs](https://licor.com/env/products/leaf-area/LI-3100C/specs).

### Inferences
- **Area and scale reference kit (cost about $0–5):**
  - Use matte black card, or a laser print on 160+ gsm card, cut into shapes:
    - a 100 × 50 mm rectangle (50 cm²);
    - a 30 mm disk (7.07 cm²);
    - a 10 × 10 mm square (1 cm²);
    - a 120 mm long thin strip (for checking length).
  - Measure each with a steel rule or caliper (±0.1–0.2 mm). That gives area truth to about 0.4 % for the 50 cm² rectangle: 0.2/100 + 0.2/50 in quadrature ≈ 0.45 %.
  - Opaque card is better than toner on film: toner on film is not fully opaque and may pass light at the edges.
- **ND step wedge from gels:**
  - Buy one half sheet each of Lee 209 (0.3), 210 (0.6) and 211 (0.9). That is about £16, within budget.
  - Cut them into strips and stack 0.3 gels to build steps of 1–4 layers.
  - The ideal stack follows T_n = T_1^n. However, each layer's nominal 50 % already includes its own two surface reflections (polyester, about 4–6 % per surface, from the Fresnel equation with n ≈ 1.6–1.65).
  - Air gaps between stacked layers create multiple reflections, so stacked T will be a little **higher** than T_1^n: about a 1–2 % relative difference per added interface. That figure is my estimate, not a sourced one.
  - So use the stack to test **monotonicity and log-linearity** of the pipeline, with a tolerance of about ±0.03 OD per step. Do not use it as an absolute standard.
- **Characterize the gels once on the box itself:**
  - Measure each gel's per-channel T in a DNG frame, laid flat in the centre.
  - Record the per-batch values and use them, not the nominal 50 %, as the reference for later JPEG and other-phone checks.
  - This turns a ±1–2 pp nominal uncertainty into a box-specific transfer standard whose repeatability is probably under 0.5 pp.
- **Gels on a backlit diffuser show the same adjacency and recycling effect as leaves.**
  - Light reflected back by the gel re-enters the diffuser, so the measured T is biased up versus a collimated measurement.
  - Comparing the gel's measured T in the box against its Y-nominal 50 % gives a crude estimate of this bias for a low-scatter object.
  - The leaf's bias will be larger, because leaves reflect more and scatter diffusely.

### Gaps
- I found no published batch-to-batch or within-sheet tolerance for Lee or Rosco ND gels, and no RGB-channel (non-photometric) transmission values. The Lee spectral chart PDF ([la-bs FL209](https://www.la-bs.com/Objets/FL209_dt.pdf)) was not machine-readable.
- I did not verify the photobiologyFilters package's own Lee 209 or 210 spectra numerically.

---

## 3. Uncertainty budget: area, length and width, and transmittance

### Takeaway
- **Area** at LeafStudio geometry is dominated by:
  1. **leaf height above the scale plane** (curl or gap): about +1.4 % area per mm of lift at 142 mm;
  2. the **segmentation threshold and edge blur** on the perimeter: about 0.5–1 % for a 20–40 cm² leaf;
  3. **uncorrected lens distortion** at the window edge.
- Pixel-scale error from the window is small (about 0.3–0.5 %) if the window's true size is measured.
- **Transmittance** is dominated by:
  1. **JPEG tone-curve and ISP non-linearity** (inverse-sRGB is not the phone's real curve);
  2. **flat-field model error** (8 % RMS can still pass QC);
  3. **adjacency and inter-reflection bias**;
  4. **white-balance drift between shots**.
- Sensor noise is negligible by comparison.
- I found no GUM-style uncertainty budget in the phenotyping literature. Smartphone radiometry (Burggraaff et al.) is the closest metrology precedent.

### Cited Findings
- **JPEG vs RAW (Burggraaff et al. 2019):**
  - Smartphone JPEG response is clearly non-linear: pixel-wise Pearson r = 0.956 (iPhone SE) and 0.918 (Galaxy S8).
  - RAW is linear within measurement error: r = 0.999 and 0.998; 99.9 % of pixels have r ≥ 0.996.
  - Inter-pixel gain variations exceed 400 %, correlated with large-scale bias and read-out noise patterns.
  - Source: [Burggraaff et al. 2019, Optics Express / arXiv 1906.04155](https://arxiv.org/pdf/1906.04155).
- **Smartphone RAW radiometry (Burggraaff et al. 2022):** reproducible between different phones within percent-level uncertainty. The main uncertainty sources are environmental and sensor noise. JPEG processing varies between brands, models and firmware. Source: [Frontiers in Remote Sensing 2022](https://www.frontiersin.org/journals/remote-sensing/articles/10.3389/frsen.2022.940096/pdf).
- Leaf-IT found the highest accuracy with the lens perpendicular to the object, and more distortion near the frame edges. Source: [PMC5696424](https://pmc.ncbi.nlm.nih.gov/articles/PMC5696424/).
- **Flattening:** the flattened (splint) method had 0.65 % error vs 5.63–12.12 % for unflattened methods in B. napus. Source: [Frontiers 2023 snippet](https://www.frontiersin.org/journals/plant-science/articles/10.3389/fpls.2023.1163700/pdf).
- The JCGM GUM framework is the standard reference for combining components (root-sum-square of standard uncertainties, k = 2 expanded). I found no phenotyping paper applying it to leaf area. Source: standard reference [JCGM 100:2008](https://www.bipm.org/documents/20126/2071204/JCGM_100_2008_E.pdf) (not fetched in this session).

### Inferences: area budget
Worked numbers, my own derivations. Assumptions:
- Camera height H = 142 mm (the worst case; use 172 mm for the best case).
- The window spans about 2,000–2,800 px across 145 mm, i.e. about 0.05–0.07 mm/px. The exact value depends on the phone and on framing.
- Example leaf: a 60 × 40 mm ellipse, area ≈ 1,885 mm², perimeter ≈ 159 mm.

| Source | Model | Typical standard uncertainty (area) | Notes |
|---|---|---|---|
| Window true size | ±0.3 mm print or assembly on 145 and 135 mm | about 0.3 % | Measure each box's window with a caliper and store it. Do not use the CAD nominal. |
| Window edge localization | ±2 px per edge at 0.06 mm/px | about 0.15 % | Sub-pixel edge fitting can reduce this. |
| Leaf lift above scale plane | Magnification (H/(H−d))², where d is the lift in mm | **+1.4 % per mm at 142 mm; +1.2 % per mm at 172 mm** | This is a one-sided bias, not random. A curled leaf with 2–3 mm mean lift gives +3–4 %. A clamp or glass reduces it. |
| Scale-plane offset | Window rim vs diffuser top surface differ by Δz | (2Δz/H): about 1.4 % per mm | Make sure the scale is defined at the diffuser top surface, where the leaf lies. |
| Segmentation threshold and edge blur | ΔA ≈ P·δ, where δ is the edge shift | δ = 1 px (0.06 mm): about 0.5 %; δ = 2 px: about 1 % | Thin, translucent leaf margins have T near the 0.85 threshold, so the bias is one-sided (under-segmentation). |
| Adjacency glow at the edge | Bright halo raises T of edge pixels | Couples with the row above | Bias direction: under-segments, so area is low. |
| Lens distortion, uncorrected | Barrel or pincushion residual after the ISP's own correction | About 0.5–2 % in area for leaves near the corners | Needs the grid test (section 5) to bound it. |
| Perspective (phone tilt θ) | Keystone; linear scale varies by about tan θ × (field half-width / H) | 1° tilt: about 0.9 % linear across the field | The fixed mount should hold tilt below 1°. Check with the grid test. |
| Pixel quantization | Negligible for areas over 1 cm² | Under 0.05 % | |

- **Combined (RSS, flat leaf, centred):** about 0.3 + 0.15 + 0.5–1 + 0.5 ≈ **0.8–1.2 % standard**, or **about ±2–2.5 % at k = 2**. That matches the LI-3100C class.
- **Curled leaves** add a one-sided +2–5 % that dominates. Report it as a limitation, or require a clamp or cover glass.
- **Length and width:**
  - These scale linearly, so the scale terms are halved: lift gives +0.7 % per mm.
  - The edge-localization term is about 2δ/L (about 0.2 % for a 60 mm length at δ = 1 px).
  - Expected about **±1 % (k = 2)** for a flat leaf.
  - Orientation (min-area rectangle vs principal axes) is a definitional choice. State it.

### Inferences: transmittance budget
Order-of-magnitude estimates.

| Source | Magnitude | Basis |
|---|---|---|
| JPEG tone curve ≠ inverse sRGB | Can be 5–20 % relative error in T at T = 0.1–0.3 | Burggraaff r = 0.92–0.96 shows strong non-linearity. Phone tone curves include contrast "S" curves and local tone mapping. **Dominant for JPEG.** |
| Local tone mapping / HDR in JPEG | Spatially varying; unbounded | Must be disabled or avoided. DNG removes it. |
| Flat-field (polynomial) model error under the leaf | Roughly equal to the fit RMS: 3 % warn / 8 % fail | The bottom 15 % fall-off (45–60 %) is not well fitted by a low-order polynomial. A blank frame is better. |
| White balance drift between frames | Several % per channel (observed visibly) | Lock WB. With a blank frame, WB must be identical to the leaf frame. |
| Adjacency / inter-reflection | Leaf T biased up by an unknown amount, possibly several % to more than 10 % relative | Not quantified in this research; see the physics researcher's notes. |
| Shot noise and read noise | Under 0.5 % per pixel; negligible once averaged over 10⁴+ pixels | |
| Gel nominal value | ±1–2 pp | Section 2 |

### Gaps
- I found no published smartphone main-camera distortion magnitudes after ISP correction. The [Arizona Applied Optics 2014 paper](https://experts.arizona.edu/en/publications/accurate-determination-of-distortion-for-smartphone-cameras/) gives a method (0.09 % method error), not typical values.
- I found no peer-reviewed GUM budget for image-based leaf area.
- I found no quantified leaf-curl area bias for backlit imaging.

---

## 4. Cross-phone reproducibility study design

### Takeaway
Use the **reliability-study conventions** from Koo & Li (2016):
- about 30 heterogeneous subjects;
- at least 3 "raters" (here, phones);
- ICC(2,1) absolute agreement for inter-phone and ICC for test-retest;
- read the thresholds against the **95 % CI**: poor < 0.5 < moderate < 0.75 < good < 0.9 < excellent.

Report:
- **Bland–Altman** bias and limits of agreement against the reference shapes or the DNG-reference phone (as Leaf-IT did vs WinFOLIA);
- **within-phone CV** from repeats.

### Cited Findings
- Koo & Li (2016): ICC below 0.5 is poor, 0.5–0.75 moderate, 0.75–0.9 good and above 0.90 excellent. The thresholds apply to the 95 % confidence interval. They recommend at least 30 heterogeneous subjects and at least 3 raters where possible. Test-retest and intra-rater designs should always use the absolute-agreement definition. Source: [Koo & Li 2016, PMC4913118](https://pmc.ncbi.nlm.nih.gov/articles/PMC4913118/).
- Leaf-IT used Bland–Altman (mean difference, 95 % limits, critical difference) with 25 leaves against a reference method. Source: [PMC5696424](https://pmc.ncbi.nlm.nih.gov/articles/PMC5696424/).
- Smartphone RAW data from different phones are reproducible within percent-level uncertainty, while JPEG processing varies between brands and firmware. Source: [Burggraaff et al. 2022](https://www.frontiersin.org/journals/remote-sensing/articles/10.3389/frsen.2022.940096/pdf).

### Inferences: proposed design
- **Phase A (do now, before 2026-12-18; 1 box, 1–3 phones):**
  - Use the CMF Phone 1, plus any 2 other phones available (borrowed). At least one phone should be RAW-capable.
  - **Objects:**
    - the 4 card shapes;
    - the gel step wedge (0, 1, 2, 3 and 4 layers of 0.3; plus 0.6 and 0.9);
    - **10 leaves**: mixed sizes of 5–80 cm², including 2 thin and 2 thick or curled ones.
  - **Repeats:** 3 placements per object per phone. Remove and replace the object each time; the phone stays mounted.
  - **Area statistics:**
    - ratio-to-truth per shape (mean and 95 % CI);
    - within-phone CV;
    - for leaves, Bland–Altman of each phone vs the CMF DNG reference.
  - **Transmittance statistics:**
    - per-step measured OD vs layer count (slope and R²);
    - within-phone CV of mean leaf T;
    - between-phone difference.
- **Phase B (later, research-grade):**
  - 30 leaves, at least 3 phones of different brands, 3 repeats, and 2 boxes. That gives 540 images: feasible in a day.
  - Use a two-way random-effects model, ICC(2,1) absolute agreement, with phone and box as factors. A variance-components breakdown shows how much variance comes from leaf vs phone vs box vs placement.
  - The area reference for real leaves would be a flatbed scanner at 600 dpi with a scale bar, or a LI-3100C if one can be borrowed.
- **Proposed acceptance criteria (my recommendation; not taken from a source):**
  - Area on shapes of 7 cm² or more: |bias| ≤ 2 % and within-phone CV ≤ 1 %.
  - Area on flat leaves vs reference: Bland–Altman 95 % LoA within ±3 %.
  - Inter-phone ICC(2,1) for leaf area: lower 95 % CI bound above 0.9 ("excellent", per Koo & Li). This is easy to reach when leaves span 5–80 cm², because between-subject variance is large. So also report LoA in %.
  - Mean leaf T within-phone CV ≤ 2 % (DNG) and ≤ 5 % (JPEG, WB locked).
  - Inter-phone T: report only. Do not promise agreement for JPEG.
  - Gel wedge: each step within ±0.05 OD of the box-characterized value, and monotone.

### Gaps
- I found no phenotyping-specific guideline on sample size for inter-device agreement. The Koo & Li numbers come from clinical reliability research.

---

## 5. Lens distortion and perspective at 142–172 mm with wide phone lenses

### Takeaway
At 142–172 mm, a 145 mm window fills a field of view of about 55–60°, i.e. most of a typical main-camera frame. The window edges and corners therefore sit where residual distortion is largest.

The app scales mm/px from the window outline, so distortion biases the scale by roughly the **difference between edge and centre magnification**, not the full distortion.

A one-time **printed grid photo** is cheap and sufficient:
- if the measured grid residual is below 0.5 % linear, skip distortion correction;
- if it is larger, apply a per-phone correction, or warn that results apply only to leaves in the central area.

Use the 1× main lens. The 0.6× ultra-wide has much larger distortion.

### Cited Findings
- Smartphone main cameras are small, fixed, wide-angle lenses, and lens distortion is one of their weaknesses. Checkerboard calibration (e.g. 1,813 corners) is the usual method. Smartphone internal orientation is less stable across repeated calibrations than a DSLR's. Source: [MDPI Sensors 2024, 24(22):7311](https://www.mdpi.com/1424-8220/24/22/7311/html).
- **Recent (2025):** smartphone calibration repeatability is a concern. Grid size, grid type and distortion model all affect the result, and autofocus shifts the lens position (changing the focal length and distortion). Source: [ISPRS Archives XLVIII-G-2025, p.1669](https://isprs-archives.copernicus.org/articles/XLVIII-G-2025/1669/2025/isprs-archives-XLVIII-G-2025-1669-2025.pdf).
- A linear-regression method determines smartphone lens distortion, including keystone, with about 0.09 % average error. Source: [Univ. Arizona / Applied Optics 2014](https://experts.arizona.edu/en/publications/accurate-determination-of-distortion-for-smartphone-cameras/).
- Leaf-IT recommends keeping objects away from the image edges because of distortion. Source: [PMC5696424](https://pmc.ncbi.nlm.nih.gov/articles/PMC5696424/).

### Inferences
- **Field geometry:** the half-diagonal of the 145 × 135 mm window is about 99 mm. At H = 142 mm that is 35° off-axis; at 172 mm it is 30°.
- Phone ISPs normally apply distortion correction to JPEGs. DNGs often carry the correction only as metadata (an opcode), which is not applied by a simple linear decode. **DNG and JPEG from the same phone may therefore show different geometry.** Validate both paths separately.
- **Perspective:** focus distance matters too. At 142–172 mm, autofocus "breathing" changes magnification by a fraction of a percent, but this is self-calibrating, because the window is in the same frame.
- **Tilt:** tilt is not self-calibrating. A 1° tilt across a ±70 mm half-field at 142 mm gives a linear scale gradient of about ±0.9 %, so area varies by about ±1.7 % from one side of the field to the other. The window's average scale cancels the mean, but leaves offset to one side carry the residual.
- **Grid test procedure (do now):**
  1. Print a 5 mm or 10 mm grid of black lines on transparency film. Alternatively, print a dot grid on thin paper, which works backlit.
  2. Verify the printed pitch with a ruler over 100 mm, and record the printer scale.
  3. Lay it on the diffuser and shoot with the 1× lens at the locked settings.
  4. In the leafcal tool, detect the line intersections and fit an affine transform (or a homography). Report:
     - the residual RMS and maximum in mm, and in % of the local pitch;
     - the scale difference between the central 50 % and the outer ring;
     - the keystone (homography terms, i.e. tilt).
  5. **Thresholds:**
     - affine residual ≤ 0.5 % of distance: no correction needed;
     - 0.5–1.5 %: correct with a radial k1 model fitted to the grid, per phone;
     - above 1.5 % or tilt above 1°: fix the mount, or check the lens selection.
- A full checkerboard intrinsic calibration (OpenCV) is research-grade and phone-specific. It must be redone for each customer phone, so it is not a shipping requirement.

### Gaps
- I found no sourced typical post-ISP radial distortion values for modern phone main cameras at close focus. The numbers above are estimates to be replaced by the grid test.

---

## 6. Minimal pre-shipping acceptance test per box (customer-rerunnable)

### Takeaway
Five photos, under 10 minutes, with references under $25 per box. This mirrors how LI-COR (verifiable shapes) and Leaf-IT (printed shapes, repeat placement) establish trust, plus a gel wedge for the transmittance path.

### Cited Findings
- LI-COR's accuracy specification assumes calibration on verifiable shapes. Source: [LI-COR specs](https://licor.com/env/products/leaf-area/LI-3100C/specs).
- Leaf-IT validated with printed shapes of 1, 10 and 100 cm² and repeat measurements. Source: [PMC5696424](https://pmc.ncbi.nlm.nih.gov/articles/PMC5696424/).
- Lee 209 0.3 ND: Y 50 % under 3200 K, about £5 per half sheet. Source: [Lee Filters Direct](https://leefiltersdirect.com/collections/lighting/products/209-3nd).

### Inferences: proposed kit and test
These are proposals.

**Kit per box (about $15–25):**
- matte black card shapes: a 100 × 50 mm rectangle, a 30 mm disk and a 10 × 10 mm square, each labelled with its caliper-measured size;
- a transparency grid (10 mm pitch);
- a gel wedge card: Lee 209 strips at 1, 2 and 3 layers side by side, plus a single 211 (0.9) strip, taped in a black card frame with **per-box measured T values** printed on the card;
- a small sheet of thin glass or rigid clear acrylic as an optional leaf flattener.

**Settings:** use the 1× lens, with ISO, shutter and WB locked. Use DNG if the phone supports it. Take one blank frame first.

| # | Photo | Computed | PASS | WARN | FAIL |
|---|---|---|---|---|---|
| 1 | Empty box (blank) | Existing QC: clipping, diffuser level, uniformity (core P5/P95) | Clipping 0 %; core P5/P95 ≥ 0.75 | P5/P95 0.6–0.75 | Clipping > 2 % or a dead LED zone |
| 2 | Grid | Affine residual, centre-vs-edge scale, tilt | Residual ≤ 0.5 %; tilt ≤ 1° | 0.5–1.5 % | > 1.5 % |
| 3 | Shapes, centred | Area ratio to truth for each shape | All within ±2 % (the 1 cm² square within ±5 %) | ±2–4 % | Beyond ±4 % |
| 4 | Shapes moved to the corners | Same | Same limits; the corner-vs-centre difference ≤ 1.5 % | | |
| 5 | Gel wedge (with the blank as flat field) | Per-channel OD per step; slope of OD vs layers; deviation from the card's printed values | Monotone; each step within ±0.03 OD (DNG) or ±0.06 OD (JPEG) of the printed value | Up to 2× the PASS limits | Non-monotone, or beyond 2× the limits |
| 5b | Repeat photo 5 after 1 minute without touching anything | Step-wise T difference (WB and auto-exposure stability) | ≤ 1 % | 1–3 % | > 3 % (the settings lock is not working) |

**How to read the results:**
- At factory, run with the CMF Phone 1 in DNG and save the results as the box certificate.
- The customer reruns with their own phone. Photos 3–4 validate their phone's area path; photo 5 validates their phone's tone curve against the box certificate.
- If JPEG photo 5 fails while DNG passes, the inverse-sRGB linearization is wrong for that phone. The app should then fit a per-phone tone curve from the wedge (5 points, with T = 1 at the diffuser), or report T values as "uncalibrated".

**Note on current QC:**
- The 8 % fit-RMS FAIL threshold allows a flat-field error larger than the whole ND step tolerance above. Tighten it to 3 % FAIL when a blank frame is unavailable.
- Prefer requiring the blank frame (photo 1) for any transmittance result.

### Gaps
- None of these pass/fail numbers come from a published standard. They are derived from the uncertainty budget in section 3 and LI-3100C-class accuracy. Revise them after the Phase A data.
- I have not verified that a 3-layer Lee 209 stack stays within the camera's usable range at locked exposure. At about 12.5 % T it should; at 0.9 + 0.9 it might not.
