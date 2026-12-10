# Color and tone calibration of phone cameras with low-cost transmissive targets (LeafStudio backlit box)

Scope: what the bare diffuser, a gray/ND ramp and a color-patch CCM each correct; which correction model; linearization of phone JPEGs; cheap transmissive targets and how to assign their "true" values; white-LED metamerism; RAW vs JPEG; precedent; target placement. Ends with a concrete "do now" and "later" target and fit.

Note on sourcing: about 15 tool calls were used. Several primary PDFs (Finlayson 2015 TIP, Kucuk 2022) were blocked from fetching, so their exact ΔE tables are listed as gaps rather than quoted. Where a statement is standard color science and not tied to a fetched source, it sits under "Inferences".

---

## Q1. Is the working answer right? What do a white reference, a gray ramp and a CCM each correct, and which model fits best?

### Takeaway
The working answer is essentially correct and worth defending. In this geometry the diffuser is a better white reference than a gray card: it is a transmissive white sitting in the measurement plane and lit by the same source as the leaf. Dividing by it does flat-field correction plus diagonal (von Kries) white balance, but only if the data are already linear. A gray/ND ramp fixes the tone curve, which is the dominant error for JPEG. A 3×3 CCM fitted on colored patches removes channel crosstalk. With the roughly 10–15 gel patches a cheap target gives, a white-preserving 3×3 is the right model. Root-polynomial needs more patches, and a LUT needs hundreds.

### Cited Findings
- A CCM acts on linear RGB, so "it is very important that the image be properly linearized." Raw is preferred because it is "linear with gamma close to 1" — [Imatest Color/Tone (colormatrix) docs](https://docs.imatest.com/docs/colormatrix)
- Imatest recommends a 3×3 CCM and supports 4×3 (affine, with an offset column) only grudgingly: "4x3 is no longer recommended". The offset "slows computations and rarely improves the results" — [Imatest](https://docs.imatest.com/docs/colormatrix)
- A CCM needs "at least 9 distinct color patches". The 24-patch ColorChecker usually gives "excellent results" — [Imatest](https://docs.imatest.com/docs/colormatrix)
- Imatest offers optional row/column-sum constraints, and the column-sum constraint preserves white balance — [Imatest](https://docs.imatest.com/docs/colormatrix)
- For trichromatic cameras, the "minimum mean ΔE2000 is typically around 3". Imatest's best raw example (ΔE00 ≈ 3) is "about as good as we've ever seen for trichromatic cameras", and a processed-image example reached ΔE00 mean 3.11. Only a 7+ channel multispectral camera got below 1 — [Imatest](https://docs.imatest.com/docs/colormatrix)
- Root-polynomial correction (Finlayson, Mackiewicz, Hurlbert, CIC 2011 and IEEE TIP 2015) replaces polynomial terms with their k-th roots. The 2nd-order set is R, G, B, √RG, √RB, √GB (a 6×3 mapping), and unlike ordinary polynomial correction it is exposure invariant. The authors report that it improves on linear correction on real and synthetic data — [UEA eprint](https://ueaeprints.uea.ac.uk/id/eprint/52673/); [colour-science implementation](https://colour.readthedocs.io/en/v0.4.4/generated/colour.characterisation.colour_correction_Finlayson2015.html)
- An independent comparison (Kucuk et al. 2022) found that polynomial and root-polynomial regressions beat a neural network, and recommended optimizing in a perceptual space (CIELAB / ΔE2000) — [Kucuk et al. 2022](https://www.cl.cam.ac.uk/~rkm38/pdfs/kucuk2022_color_correction_cmp.pdf)
- Nixon et al. (PLoS One 2020, raw smartphone images) chose a linear 3×3 to XYZ. They rejected plain polynomial because it is not exposure-independent. They rejected root-polynomial because it "can lead to overfitting when only 24 patches are used" — [Nixon et al. 2020, PMC7098568](https://pmc.ncbi.nlm.nih.gov/articles/PMC7098568/)
- Matrix correction with a reference chart cut inter-device and lighting-dependent color variation by 65–70 % (ΔE) in a 2025 analytical-chemistry study (recent) — [Springer, Anal. Bioanal. Chem. 2025](https://link.springer.com/article/10.1007/s00216-025-06021-9)
- A linear CCM reduced smartphone color error by 67–77 %, reaching ΔE < 2.3 in a dermatology study (recent, arXiv 2025). The same authors warn that good perceptual ΔE did not guarantee that the clinical biomarkers were preserved — [arXiv 2512.21988](https://arxiv.org/html/2512.21988v2)

### Inferences
- **Division by the diffuser is exact for the illuminant component.** The leaf and the surrounding bare diffuser are lit by the same LED-plus-diffuser emission, so dividing each channel by the local diffuser level cancels LED color, LED drift, camera WB gains, exposure and vignetting together. A gray card in reflective photography does the same job, but the diffuser does it per pixel and in the measurement plane. This answers the professor directly: the diffuser *is* the gray card here. It does not replace the ramp or the CCM, because:
  1. It is a single level (T = 1), so it says nothing about the shape of the tone curve between 0 and 1. A leaf sits at T ≈ 0.02–0.3, far down the curve.
  2. It is a diagonal correction, so it cannot undo crosstalk between the camera's broad, overlapping R/G/B sensitivities. That needs off-neutral patches (the "RGB patches" the professor mentions).
- **How the error budget ranks for JPEG.** Tone-curve error (Q2) is likely to bias leaf transmittance far more than the lack of a CCM. A CCM fitted on non-linear data is also meaningless (Imatest). So the priority order is: linearize (ramp) > flat field / WB (diffuser, already done) > CCM (patches).
- **Model choice for a gel target with about 12 patches:**
  - 3×3: 9 parameters, or 6 with a white-preserving row-sum constraint (1,1,1)→(1,1,1). This is the right choice.
  - Affine 3×4: Imatest says it rarely helps. In a backlit box, the offset would mostly soak up veiling glare (flare), which is better measured directly with an opaque patch and subtracted.
  - Root-polynomial 2nd order: 18 parameters, which is overfit-prone at fewer than about 24 patches (Nixon). Revisit it with 30 or more gel patches.
  - 3D LUT: needs hundreds of patches. Not feasible with gels.
- **Expected accuracy.** The ColorChecker literature suggests about ΔE00 3 (mean) as the realistic floor for a 3×3 on a well-linearized trichromatic camera. With gel "true" values derived from published curves and an assumed LED spectrum (Q3), the reference uncertainty alone is likely to be several ΔE. LeafStudio should therefore not claim absolute ΔE. It should report inter-phone consistency and repeatability.

### Gaps
- I could not retrieve the actual ΔE tables from Finlayson 2015 (TIP) or Kucuk 2022: the PDFs were blocked or binary. The relative gain of root-polynomial over 3×3 (often quoted as roughly 10–30 % on synthetic data) is therefore unverified here.
- I found no study of CCMs fitted on *transmissive gel* targets.

---

## Q2. Linearization: inverse sRGB vs the phone's real tone mapping. Can an in-frame ND step wedge recover the curve per image? How many steps and what density range?

### Takeaway
Inverse sRGB is only a guess for phone JPEGs. Phones apply scene-adaptive global and often *local* tone mapping, and no global curve can undo local tone mapping. An in-frame ND wedge with about 8–12 steps spanning D ≈ 0–2.0 (T = 100 % to 1 %) fixes the global curve per image. That range covers leaf transmittance in all three channels. Nothing fixes local tone mapping except RAW, or turning the phone's processing off.

### Cited Findings
- "A good CCM cannot be calculated after local tone mapping has been applied" — [Imatest](https://docs.imatest.com/docs/colormatrix)
- Imatest linearizes by fitting the grayscale patches ("Settings 5, 6, 9", with 9 recommended) instead of assuming an encoding. A fixed manual gamma (e.g., 0.55) is "reasonable (but far from perfect)" — [Imatest](https://docs.imatest.com/docs/colormatrix)
- Smartphone tone mapping is "dynamically adjusted depending on the scene", which distorts measured amplitudes and makes them inconsistent between scenes. Forcing a linear tone-map mode plus a per-phone calibration lowered the error — [Frontiers in Digital Health 2023](https://www.frontiersin.org/articles/10.3389/fdgth.2023.1301019)
- Nixon et al. call JPEG pipeline output "unsuitable for scientific use" (interpolation, channel scaling, compression) and work from raw Bayer data instead — [Nixon et al. 2020](https://pmc.ncbi.nlm.nih.gov/articles/PMC7098568/)
- Stouffer transmission step wedges, as reference products:

  | Model | Steps | Increment ΔD | Dmax |
  |---|---|---|---|
  | T1015 | 10 | 0.15 | 1.40 |
  | T2115 | 21 | 0.15 | 3.05 (1/2" × 5") |
  | T3110 | 31 | 0.10 | 3.05 |
  | T4105 | 41 | 0.05 | 2.05 |
  | T4110 | 41 | 0.10 | 4.05 |

  Some calibrated versions conform to NIST SRM 38120C. Prices are not on the page — [Stouffer transmission wedges](https://www.stouffer.net/TransPage.htm)
- Imatest excludes patches with any channel above 99 % of maximum and warns that bright backgrounds cause flare that "fogs shadows" — [Imatest](https://docs.imatest.com/docs/colormatrix)

### Inferences
- **Why this matters here specifically.** Transmittance = (leaf linear) / (diffuser linear). If the true curve differs from sRGB, the ratio is biased most at low T, which is exactly where the leaf's red and blue channels sit (chlorophyll absorption). Even a modest shadow lift or contrast curve from the phone can bias a 3 % red transmittance by tens of percent relative. The 0.85 segmentation threshold sits high on the curve and is less affected.
- **Wedge design.**
  - Use about 8–12 steps from D = 0 to about 2.0 in steps of 0.15–0.3. ΔD = 0.15 is half a stop, and 0.3 is one stop.
  - Add one opaque patch (D > 3, e.g., black card or folded foil) to measure the flare and black floor. Subtract that floor before fitting.
  - D ≈ 2 matches the 8-bit JPEG floor. Below T ≈ 1 % the signal is in the noise anyway.
- **Fit.** Per channel, fit a monotone curve from code value to relative linear T, anchored at the bare-diffuser step (T = 1). A 3–4 parameter form is enough with 8–12 points: gamma plus offset, or a monotone spline in log T. Use the fit RMS as a QC flag. Apply the curve *before* the flat-field division.
- **Detecting local tone mapping.** Place two short wedges, or two copies of one step, at different positions in the frame. If the same density reads differently after flat-fielding, the tone curve is position-dependent, so local tone mapping is active. Flag the frame and tell the user to switch to DNG or turn off HDR / scene optimizer.
- **What the wedge's own densities must be.** Stacked ND gels are not calibrated. Each added sheet adds about 8 % Fresnel loss (two air interfaces), and gels are not perfectly neutral. Measure each step's per-channel relative transmittance *once* with a phone shooting DNG (linear raw), then store those values with the box (see Q3). The wedge then carries its own channel-specific densities, and its non-neutrality becomes harmless.

### Gaps
- I found no published measurement of how far typical Android JPEG tone curves deviate from sRGB at T = 1–10 %, nor of how often local tone mapping is active with HDR switched off. This should be measured on the CMF Phone 1 by comparing JPEG and DNG of the same wedge.
- The current price of a Stouffer T2115 was not found online.

---

## Q3. Low-cost transmissive targets: gels, ND gels, stacks, transparencies, step wedges. How well are their spectra known and how stable are they? How do you assign "true" values with no spectrometer?

### Takeaway
Theatrical gels from Rosco and Lee come with published spectral transmission curves (SED). These are *typical* curves, not lot-calibrated. Dye formulations change over the years, and fading is driven mainly by heat, which is low with LEDs. Use them as follows:
- **ND gels** (Lee 209/210/211 = 0.3/0.6/0.9) to build the wedge.
- **8–12 colored swatches** for the CCM.

Assign "true" values by *relative* calibration: measure the actual target once with a DNG-capable phone, and use published spectra × nominal LED SPD × CIE observer only as a cross-check. Printed transparency film is a poor choice (inkjet dot pattern, unknown and unstable spectra).

### Cited Findings
- Lee 209 (0.3 ND) transmits 51.2 % under Source C (6774 K) and 50 % under 3200 K tungsten. The datasheet includes a 400–700 nm transmission curve. Lee claims no added coloration, a marketing claim I could not check independently — [Lee 209 datasheet](https://www.la-bs.com/Objets/FL209_dt.pdf); [Lee Filters Direct](https://leefiltersdirect.com/collections/lighting/products/209-3nd)
- An independent academic comparison of ND filters (not of Lee gels) found that "neutral density filters are far from being truly neutral" and alter the spectrum — [core.ac.uk 401690867](https://core.ac.uk/download/401690867.pdf)
- Rosco publishes SED curves for every filter in its swatchbooks and in the online myColor tool. It stresses that SED curves matter more with spiky LED sources — [Rosco: How to choose a color filter](https://spectrum.rosco.com/index.php/2016/04/how-to-properly-choose-a-color-filter)
- Rosco on fading:
  - Filter life depends on color, fixture and lamp, dimmer level and run time, so "it is impossible to assign a 'life'".
  - Heat is the main fading driver.
  - Surface-coated filters fade most, and dye dispersed through the base is most stable.
  - Swatchbooks should be replaced every 3–5 years because dye formulations change.

  — [Rosco/Full Compass color filter information](https://www.fullcompass.com/common/files/4744-ColorFilterInformation.pdf); [Rosco EMEA](https://emea.rosco.com/en/node/1776)
- Nixon et al. note that when a ground-truth XYZ cannot be measured, "it is easy to overlook" how large the effect of the device-to-XYZ mapping is. They calibrate each device once with its own mapping — [Nixon et al. 2020](https://pmc.ncbi.nlm.nih.gov/articles/PMC7098568/)
- Imatest notes that even ColorChecker reference sets from X-Rite and Pascale differ by about mean ΔE 2. Reference-value uncertainty is a real part of the error budget — [Imatest colorcheck reference](https://imatest.com/support/docs/5-2/colorcheck_ref)

### Inferences
- **Option A: "true" values from published spectra.**
  - Compute XYZ = Σ τ_gel(λ) · S_LED(λ) · x̄ȳz̄(λ), normalized to the bare-diffuser white (τ = 1), and convert to linear sRGB / CIELAB.
  - The uncertainties stack up: digitized typical SED curves, lot-to-lot dye variation, an unknown actual LED phosphor spectrum (only CCT is known), and the diffuser's own slight color. This is probably good to a few ΔE for saturated gels. It is not good enough to claim calibrated colorimetry.
- **Option B: relative calibration (recommended).**
  - Choose one reference phone shooting DNG with locked settings.
  - Linearize via the DNG, apply its embedded ColorMatrix/ForwardMatrix (or Option A as a check), flat-field, and read each target patch.
  - Those values become the stored "truth" for *that physical target*. Every other phone's JPEG is mapped to them.
  - This gives cross-phone consistency, which is what leaf comparisons actually need. It avoids pretending to absolute accuracy.
  - Characterize each box's target, or each cut batch from the same sheet, once.
- **The wedge's own values** are measured the same way: per-channel linear ratios from the DNG reference phone. A linear sensor makes the ratio exact up to noise and flare, and a raw sensor's linearity is generally excellent.
- **Fading control.** Keep a sibling cut from the same sheet in the dark as a "witness". Re-shoot the in-box target next to the witness every few months, and replace it if any channel drifts by more than about 2 %. LED heat at the diffuser is low, but the blue pump at 450 nm is the photochemically active part. Darker blues, magentas and other saturated colors are the likely first to drift (inference; not measured).
- **Approximate costs (not verified from a source).** Lee/Rosco swatchbooks are often free or a few dollars. Full ND gel sheets (about 50 × 60 cm) are typically on the order of US$10–15 each. One sheet each of 0.15/0.3/0.6/0.9 ND can make wedges for dozens of boxes, so the per-box target cost is a few dollars.
- **Avoid printed transparency film** as a calibration patch. Halftone or inkjet dots alias with the phone's pixel grid, ink spectra are unpublished, and inkjet dyes fade. It is fine for a geometric or scale reference, not for color.

### Gaps
- I found no LED-specific fade rate data for any Rosco or Lee color.
- I found no independent spectral measurement of Lee 209/210/211 neutrality.
- Lot-to-lot tolerance of gel transmittance is not published in what I found.

---

## Q4. Does the white-LED spectrum (blue pump plus phosphor) limit CCM accuracy? What is the best achievable for leaf green and red and for chlorophyll ratios?

### Takeaway
Yes, but modestly, and mostly through camera metamerism. A camera whose sensitivities are not linear combinations of the CIE functions cannot match the observer for all spectra, and the spiky, discontinuous LED spectrum makes that mismatch depend on the spectrum. A CCM fitted on gels is only as good for leaves as the gels resemble leaf spectra, so include leaf-like greens and yellow-greens. For chlorophyll indices, colorimetric accuracy is the wrong target. Linear, per-channel *camera-band* transmittance ratios are robust and phone-specific, and can be harmonized across phones with the same CCM.

### Cited Findings
- Phosphor-converted white LEDs vary widely in spectrum at the same nominal CCT. Illuminant metamerism means matches that hold under one source fail under another — [Konica Minolta: light and illuminants](https://sensing.konicaminolta.eu/mi-en/colourblogtop/colour-blog/lightandilluminants)
- Pseudo-white LEDs (blue plus yellow phosphor) have a discontinuous spectrum and low CRI, and knowing the actual illuminant spectrum enables more accurate white balance — [US patent 8598798](https://image-ppubs.uspto.gov/dirsearch-public/print/downloadPdf/8598798)
- Matching an illuminant *as seen by the camera* (using camera sensitivities) gave better color reproduction than matching the illuminant spectra directly — [Wenger et al., EGSR 2003](https://vgl.ict.usc.edu/Research/CMLR/wenger-cmlr-egsr2003-print.pdf)
- Perceptual (ΔE) color accuracy after correction did not guarantee preservation of clinically relevant color biomarkers on smartphones — [arXiv 2512.21988 (2025, recent)](https://arxiv.org/html/2512.21988v2)

### Inferences
- **The illuminant itself cancels.** It is common to leaf and diffuser, so the flat-field division removes it. What remains is that leaf spectra (steep red-edge absorption, a green peak near 550 nm) are integrated over each phone's particular R/G/B bands. Two phones see different "red transmittance" for the same leaf. A CCM to a common space reduces that difference, but cannot remove it fully, because three numbers cannot encode the spectrum.
- **Best achievable, as a rough expectation (inference).**
  - Greens and yellow-greens, after a 3×3 trained on leaf-like gels: perhaps ΔE00 about 2–4.
  - Deep reds and blues, where leaf transmittance is about 1–5 % and the signal is near the noise or flare floor: the error is dominated by flare and JPEG quantization, not by the CCM.
  - The red channel's *relative* transmittance error at T ≈ 2–3 % can easily be ±20 % unless the opaque flare patch and the wedge fit are used.
- **Chlorophyll ratios** (e.g., T_G/T_R, or normalized differences):
  - These are self-normalizing for illuminant and exposure only on *linear* data.
  - In linear camera space, ratios are stable within one phone. That is good for repeat measurements of a leaf.
  - Across phones, apply the CCM, or better, per-phone regression of the index against a SPAD reading or chemistry (see Q6 precedent).
- **Practical implication for the target.** Include 3–4 green and yellow-green gels of different saturation, plus one deep red, one amber and one blue, so the CCM is trained where leaves live.

### Gaps
- I found no published camera-sensitivity metamerism analysis for phosphor-LED backlighting of leaves.
- Without a spectrometer, the actual LED SPD is unknown. An approximate classification is possible with a cheap diffraction-grating "spectroscope" photographed by the phone (qualitative only).

---

## Q5. RAW (DNG) vs JPEG: what each phone tier can achieve and which capture settings matter

### Takeaway
DNG is the only route to trustworthy linear transmittance, and it makes the in-frame wedge a QC check rather than a necessity. JPEG can be made usable for *relative* work if the following are locked: ISO, shutter, WB (a fixed preset, not auto), HDR / Night / AI scene optimizer off, and exposure set so the bare diffuser sits at about 85–95 % of full scale and never clips. JPEG then still needs a per-frame wedge, because the tone curve can change per scene even with these locks.

### Cited Findings
- Raw is "linear with gamma close to 1" and preferred for CCM work — [Imatest](https://docs.imatest.com/docs/colormatrix)
- A raw-based smartphone pipeline with a one-time, per-device 3×3 calibration (ColorChecker, 24 patches) gave a median chromaticity error of xy ≈ 0.003–0.005. Model-level rather than device-level calibration reduced accuracy — [Nixon et al. 2020](https://pmc.ncbi.nlm.nih.gov/articles/PMC7098568/)
- Smartphone sensor repeatability is high (ΔE < 0.5). Lighting and viewing geometry dominate the error, and highly saturated colors outside sRGB create artificial discontinuities in RGB-based colorimetry — [ChemRxiv 2025 preprint (recent, not peer reviewed)](https://chemrxiv.org/engage/chemrxiv/article-details/681e85de50018ac7c53d7709)
- Scene-dependent tone mapping makes amplitudes inconsistent, and a linear tone-map mode improved accuracy — [Frontiers 2023](https://www.frontiersin.org/articles/10.3389/fdgth.2023.1301019)
- Imatest excludes saturated patches (> 99 % of max) — [Imatest](https://docs.imatest.com/docs/colormatrix)

### Inferences
- **Tier A: DNG available.**
  - Linear data. Flat-field division is exact.
  - One per-phone CCM fitted from a calibration frame, reused for the session or the phone's lifetime.
  - The wedge serves as QC only.
  - Expect leaf-channel transmittance repeatability around 1 % relative, and cross-phone consistency limited by spectral band differences (Q4).
- **Tier B: JPEG with Camera2 manual controls** (LeafDoc locks ISO, shutter and WB).
  - Per-frame wedge linearization is required.
  - Two shots a minute apart showed different white balance (from the brief). That points to either WB not truly locked, or LED/thermal drift. Both are absorbed by the diffuser division, *provided the data are linearized*.
  - Expect a few-percent bias at T > 10 %, and larger relative error at T < 5 %.
- **Tier C: JPEG with auto pipeline** (no manual control, HDR forced). Treat results as qualitative. The two-wedge consistency check should flag them.
- **Exposure rule.** Expose for the diffuser just below clipping. The current clipping > 2 % = FAIL rule is right. The darkest useful wedge step tells you the effective dynamic range per frame, and should be logged.
- **Settings to require in-app:** disable HDR, Night, scene optimizer and beauty/AI modes; fixed WB preset or manual Kelvin; fixed ISO (lowest); fixed shutter; AF locked on the leaf plane; no digital zoom; maximum JPEG quality.

### Gaps
- I found no published head-to-head JPEG vs DNG ΔE2000 comparison for the same phone after correction.
- Whether the CMF Phone 1 exposes RAW via Camera2 must be checked on the device.

---

## Q6. Precedent: smartphone colorimetry and plant phenotyping with in-frame targets, especially transmissive or backlit

### Takeaway
Backlit or transmitted-light smartphone chlorophyll estimation is well established and works well when it is regressed against SPAD or chemistry. Most precedent, however, uses *reflective* color cards (ColorChecker, SpyderCHECKR) and affine or 3×3 corrections (PlantCV), and validates by regression on the end trait, not by ΔE. I found no published plant work that uses a transmissive gel color target. LeafStudio's approach is novel enough that it needs its own validation.

### Cited Findings
- Transmitted light through maize leaves, captured with a smartphone camera plus an added background light ("LASAP"), reached R² = 0.97 against chlorophyll content (Vesali et al. 2017) — [AGRIS record](https://agris.fao.org/search/en/records/65dff5146eef00c2cea367ab)
- Lettuce leaves were placed on the lens and backlit with an SMD LED. The best index gave R² = 0.85 vs SPAD, RMSE 8.07 (Abd Aziz et al. 2021) — [AGRIS record](https://agris.fao.org/search/en/records/6671960b75507fed3402cb2f)
- Rice, outdoors, corrected with a SpyderCHECKR (reflective) card: SPAD prediction 87.9–92.3 %, chlorophyll a/b/total 65–76 % (Planta Tropika 2024, recent) — [journal.umy.ac.id](https://journal.umy.ac.id/index.php/pt/article/download/20553/9482/88013)
- Patents describe leaf-holding illuminators that capture transmitted-light images under red and white light from a mobile device — [US 10175215](https://image-ppubs.uspto.gov/dirsearch-public/print/downloadPdf/10175215); [US11885683B2](https://patents.google.com/patent/US11885683)
- PlantCV's color correction fits an affine transform by least squares from the card in the image to the target values. It auto-detects a single 4×6 card (ColorChecker Passport layout). An older routine used a 9-term (linear, square, cubic) model and reported a "deviance" figure. No ΔE benchmark is published — [PlantCV affine color correction](https://plantcv.readthedocs.io/en/latest/transform_affine_color_correction/); [PlantCV color-correction tutorial](https://plantcv.readthedocs.io/en/v3.8.0/transform_color_correction_tutorial/)
- Nixon et al. validated with a held-out custom card: 30 training and 24 test patches tailored to the colors of interest (yellows for jaundice). A task-specific card improved median accuracy by about 40 % over a generic ColorChecker — [Nixon et al. 2020](https://pmc.ncbi.nlm.nih.gov/articles/PMC7098568/)

### Inferences
- **The Nixon "custom card for the colors you care about" result** is the strongest argument for a leaf-green-heavy gel set.
- **Validation plan LeafStudio can run with phones only:**
  1. Repeatability: the same leaf, 10 shots, re-seated each time.
  2. Cross-phone: the same leaves on 2–3 phones, before and after wedge+CCM.
  3. Hold-out: keep 2–3 gel patches out of the fit and report their residual.
  4. If a SPAD meter can be borrowed, regress a G/R index against it.

  Report the coefficient of variation and inter-phone bias rather than an absolute ΔE.

### Gaps
- I found no published transmissive or gel color target for phenotyping.
- I did not retrieve the full methods of the Vesali and Abd Aziz studies (e.g., whether they linearized JPEGs).

---

## Q7. Placement, patch size, and whether the target must be in every frame

### Takeaway
Put a small ND wedge (plus an opaque patch) in **every** JPEG frame, along the brightest, most uniform edge of the window: the top, away from the bottom 15 % fall-off. Exclude its pixels from the flat-field fit. Put the full color-gel set in a **calibration frame** once per phone per session, or once per phone for DNG. Patches should be at least about 8 × 8 mm with opaque gaps of about 2 mm, giving more than 100 × 100 usable pixels each.

### Cited Findings
- Imatest finds that placing the chart within the central third of the frame (linearly) is usually sufficient, and warns about flare from bright backgrounds — [Imatest](https://docs.imatest.com/docs/colormatrix)
- Calibrate once per device and reuse the mapping when illumination is controlled. Device-specific beats model-level calibration — [Nixon et al. 2020](https://pmc.ncbi.nlm.nih.gov/articles/PMC7098568/)
- Phone tone mapping is scene-dependent — [Frontiers 2023](https://www.frontiersin.org/articles/10.3389/fdgth.2023.1301019)

### Inferences
- **Scale.** The 145 mm window spans roughly 2000–3000 px on a 12 MP phone at 142–172 mm, about 15–20 px/mm. An 8 mm patch is about 130 px. Trim 20 % margins on each side to avoid edge glow, adjacency and gel-edge scatter, and you are still left with more than 70 × 70 px (about 5000 px averaged). That is ample.
- **Wedge strip footprint.** About 8 steps + 1 opaque patch, each 8 mm with 2 mm gaps, fits in a 90 × 10 mm strip. That costs about 7 % of the window area, so it must not eat into the "≥ 8 % bare diffuser" QC budget. Count bare diffuser excluding the strip.
- **Flare.** A bright surround fogs dense steps. Separating steps with opaque gaps and reading the opaque patch's value as the flare floor F (subtract F before fitting) is essential. Flare is likely to vary with leaf size (less bright area means less flare).
- **Location.** Use the region where the box is brightest and most uniform (top, about 98 %). The flat-field division handles slope, but a well-lit wedge maximizes SNR on the dense steps. A second short 3-step wedge at the opposite side gives the local-tone-mapping check (Q2).
- **Mounting.** Laminate the gels between two thin clear sheets, or tape them under a black card mask with cut windows. Lay them flat on the diffuser, in contact like the leaf, so they share the leaf's geometry. Mark the orientation so the software can find the strip (e.g., the opaque patch at one end, plus a fiducial).
- **Color set: calibration frame only.** Shoot it when a phone is first used with the box, and again whenever ISO, shutter or WB change. With JPEG, also shoot it at the start of each session. Store the CCM in the session metadata.

### Gaps
- I did not measure how much flare varies with leaf coverage in this box. It should be measured with the opaque patch on the CMF Phone 1.

---

## Recommendation summary (for the report writer; all items derive from the findings above)

**Do now (ship around 2026-12-18), under about US$15 per box:**
1. **ND wedge strip.** Cut from Lee/Rosco ND gel sheets: 0.15 (if available), 0.3, 0.6 and 0.9 ND, stacked to give about D = 0, 0.3, 0.6, 0.9, 1.2, 1.5, 1.8, (2.1). Add one opaque patch. Mount the steps 8 × 8 mm with 2 mm black gaps along the top edge of the window.
2. **Measure the wedge once** with a DNG-capable phone (locked settings, linear raw, flat-fielded). Store per-channel relative T for each step in the box's calibration file.
3. **Software, per JPEG frame:**
   1. Subtract the opaque-patch flare floor.
   2. Fit a monotone per-channel tone curve to the wedge.
   3. Linearize.
   4. Run the existing flat-field division (wedge pixels masked out).
   5. Add QC: wedge fit RMS above about 3 % = WARN; two-wedge mismatch = WARN "local tone mapping suspected, use DNG / disable HDR".
   6. Keep inverse sRGB only as a fallback when no wedge is detected.
4. **No CCM yet.** Report camera-RGB transmittance and state that cross-phone color comparisons are not yet calibrated.

**Later (research-grade):**
1. **Gel color set.** Use 10–14 swatches (3–4 leaf greens and yellow-greens, red, amber, yellow, blue, cyan, magenta, plus 2 ND), with values assigned by the reference-phone DNG and cross-checked against Rosco/Lee SED curves × a nominal phosphor-LED SPD × CIE 1931 2°.
2. **Fit a white-preserving 3×3 CCM** per phone, minimizing ΔE00 or least squares on linear values. Hold out 2–3 patches for validation.
3. **Move to root-polynomial** only with more than 24 patches.
4. **Buy one Stouffer T2115** (21 steps × 0.15, Dmax 3.05) per lab, not per box, as a traceable reference to re-verify the gel wedges.
5. **Witness-sample fade monitoring;** replace targets if drift is above about 2 %.
6. **Validate** by repeatability, cross-phone bias and (if possible) SPAD regression rather than by absolute ΔE.
