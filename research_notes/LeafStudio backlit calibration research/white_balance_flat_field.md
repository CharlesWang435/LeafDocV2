# White balance and flat-field correction for the LeafStudio backlit lightbox (as distinct from color correction)

Scope: how LeafStudio's "divide by a fitted polynomial surface or by a blank frame" step compares with established flat-field and white-balance practice, and what to change. Color correction (CCM, tone ramps, transmissive targets) belongs to other researchers. It is covered here only where it marks the boundary of what a flat field can do.

Source-quality note: the strongest sources here are the Android Camera2 reference (primary), Burggraaff et al. 2019 (SPECTACLE, *Optics Express*, peer-reviewed, smartphone-specific), the BaSiC microscopy paper (*Nature Communications* 2017), and observatory and university flat-field procedures. The LED thermal numbers come from weaker sources: patents, a DOE report and a small-journal paper. I could not open the Cree thermal-management PDF; its numbers are taken from a search-result summary and are flagged. No source found was later than 2024, except a 2025 arXiv preprint on CCM interpolation, mentioned once and marked "recent".

---

## 1. Standard flat-field practice, and when a fitted smooth surface is acceptable versus a measured blank frame

### Takeaway
Standard practice in astronomy, microscopy and EMVA 1288 is measured: (raw − dark) / normalized(flat − dark), using a stack of flats taken close in time to the data. A fitted smooth model is acceptable only when the true illumination is smooth on the scale of the gap it must bridge. SPECTACLE found a radial polynomial good to ~0.5–1.5 % RMS for phone vignetting, but it also saw a "steep cut-off" (mechanical vignetting) in one camera that such models do not follow. LeafStudio's sharp bottom-edge falloff (to 45–60 % over ~15 % of the window) is that kind of feature. A degree-2/4 polynomial fitted around a leaf cannot represent it, and will both misfit the edge and distort the interior. The best fix is a hybrid: a measured blank frame for the shape, times a degree-0/1 per-channel correction fitted to the bare diffuser in each leaf frame for level and white-balance drift. This is the same split ESO uses: dome flats for fine structure, twilight flats for the large-scale shape.

### Cited Findings
- Standard astronomy sequence: subtract master bias (and dark where needed) from the flats; average the stack into a master flat per filter, rejecting extreme values; normalize each flat by its mode or median; divide science frames by the normalized master flat. — [Sonoma State AFH, Image Calibration](https://afh.sonoma.edu/home/observe/image-calibration); [Bristol astro-wiki, Flat Fields](https://www.star.bris.ac.uk/bjm/astro-wiki/Flat-Fields.html); [THELI calibration docs](https://astro.uni-bonn.de/theli/gui/calibration.html)
- Flats "must be taken immediately before an observing session": a generic master flat is not reliable across nights. — [Sonoma State AFH, Obtaining Calibration Images](https://afh.sonoma.edu/?p=1037)
- ESO OmegaCAM builds its master flat as a hybrid: dome flats supply pixel-to-pixel structure, twilight flats supply the global (large-scale) shape. — [ESO OmegaCAM flat QC](https://www.eso.org/qc/OMEGACAM/qc/flat_QC1.html)
- EMVA 1288 defines DSNU as the spatial standard deviation of the dark image. PRNU is the spatial standard deviation of (light − dark), normalized by the mean light-minus-dark signal and measured with averaged frames at ~50 % saturation, so temporal noise is averaged out. Flat-field correction is "very sensitive to modifications of the system parameters (exposure time, temperature)". — [Imatest, Uniformity statistics / EMVA 1288](https://www.imatest.com/docs/uniformity-statistics/); [Wikipedia, Fixed-pattern noise](https://en.wikipedia.org/wiki/Fixed-pattern_noise); [EMVA 1288 3.1rc2 PDF](https://www.emva.org/wp-content/uploads/EMVA1288-3.1rc2.pdf)
- Microscopy splits shading correction into "prospective" methods (flat field S(x) and dark field D(x) from extra reference images) and "retrospective" methods (estimated from the data themselves, e.g. BaSiC's sparse + low-rank model). Retrospective estimates from CIDRE and CellProfiler are "sensitive to outliers", and most methods neglect the dark field. — [Peng et al. 2017, BaSiC, Nat. Commun.](https://www.ncbi.nlm.nih.gov/pmc/articles/PMC5472168/)
- SPECTACLE (smartphones and consumer cameras):
  - Flat fields were taken with an integrating sphere (±1 % uniformity) and fitted with the DNG radial vignetting model g = 1 + k0r² + … + k4r¹⁰ plus an optical center.
  - Maximum correction factors were 1.43 (Galaxy S8), 2.03 (iPhone 6S), 2.42 (iPhone SE) and 2.79 (DJI Phantom 4).
  - Fit RMS residuals were 1.4–3.1 % on unsmoothed data and ≤0.7 % after smoothing, i.e. mostly pixel noise and dust, not model error.
  - "A pixel-by-pixel map is needed only for sub-percent precision."
  - The Phantom showed a "steep cut-off near the corners" from mechanical vignetting.
  - — [Burggraaff et al. 2019, Opt. Express 27(14):19075 (ar5iv)](https://ar5iv.arxiv.org/html/1906.04155)
- SPECTACLE DIY flats (overcast sky, sun and paper, monitor and paper) differed from the sphere by 4–5 % RMS. Six replicate monitor flats varied by ~3 % because of paper nonuniformity. — [Burggraaff et al. 2019](https://ar5iv.arxiv.org/html/1906.04155)
- SPECTACLE: the iPhone SE's built-in vignetting model left 5.9 % RMS residual, against 0.5 % for a measured fit. — [Burggraaff et al. 2019](https://ar5iv.arxiv.org/html/1906.04155)

### Inferences
- **What LeafStudio's division actually corrects.** The image of the bare diffuser at pixel (x,y) and channel c is (LED/diffuser radiance) × (lens vignetting and phone lens shading correction) × (pixel PRNU). Dividing a leaf frame by it cancels all three, so long as they are identical in the two images (or in the fitted surface). Per SPECTACLE, phone PRNU and smoothed-model residuals are below 1 %, so they are negligible next to the box's 20–50 % illumination structure. The flat field here is mainly an **illumination** correction, not a sensor correction.
- **The fitted surface is retrospective estimation** (in BaSiC's terms) from a single frame, with a hole where the leaf is. It is valid only if:
  - (a) the true illumination under the leaf is a smooth interpolation of the visible ring of diffuser, and
  - (b) the leaf does not change the illumination (the inter-reflection question, covered elsewhere).

  For a small leaf in the flat central region, (a) probably holds to ~1–3 %. For a large leaf, or a leaf reaching the bottom 15 %, the polynomial is **extrapolating** across the falloff. It will typically overshoot (Runge-type ringing at degree 4) or smear the falloff into the interior.
- **Fit RMS is a misleading QC metric for this.** RMS is computed on the bare diffuser pixels the fit was trained on. It does not measure error under the leaf, which is the quantity of interest. A held-out check would be better: fit with a synthetic leaf mask on a blank frame and measure error inside the mask.
- **The 0.85 re-segmentation interacts with the falloff.** Bare diffuser in the bottom band sits at 45–60 % of peak. If the fitted surface under-follows it, that diffuser reads as transmittance < 0.85 and gets classified as leaf. This inflates area and biases the next fit iteration. This is a concrete failure mode of the current pipeline whenever the falloff band is in view.
- **Alternative surface models, ranked for this problem:**
  1. **Blank × low-order residual (hybrid).** Compute T = I_leaf / (B_blank · P), where P is a per-channel degree-0 (or degree-1 plane) fit of I_leaf / B_blank over bare diffuser pixels. B carries the sharp edge and LED-strip structure. P absorbs exposure, LED warm-up and global white-balance differences between the blank and leaf shots. A degree-0/1 term extrapolates safely under a leaf, unlike degree 4. This is the OmegaCAM dome × twilight logic in miniature. **Best value.**
  2. **Tensor-product B-spline / thin-plate spline** fitted to bare diffuser. These follow local features better than a global polynomial, but extrapolate poorly into large masked holes. They are only marginally better than a polynomial where the leaf covers the edge.
  3. **Physically-shaped model** (polynomial × an edge term such as a logistic in y for the bottom falloff). This is feasible, but needs per-box tuning and is no better than simply measuring B.
  4. **Masked or cropped window.** Exclude the bottom ~15 % from the measurement window (or mark it "uncalibrated") when no blank exists. This is cheap and robust.
- **Dark frame.** In RAW, subtract the DNG BlackLevel; SPECTACLE found bias within <1 ADU of the EXIF value and dark current <2 ADU/s RMS, negligible at sub-second exposures. In JPEG the black level is already removed, but the tone curve's toe makes the dark end nonlinear. Hence "diffuser level < 0.12 = WARN" is reasonable, and a dark leaf's transmittance near 0.02–0.05 is unreliable in JPEG.

### Gaps
- I found no peer-reviewed head-to-head comparison of polynomial versus spline versus measured flat for **masked-hole interpolation**. The ranking above is reasoning, not a cited result.
- I could not retrieve the normative EMVA 1288 text, only Imatest's and Wikipedia's restatements.

---

## 2. How often must a blank frame be taken; its stability across sessions, placement, exposure and warm-up; scaling to other exposures

### Takeaway
Treat the blank as valid only for the same phone, the same physical placement, the same locked capture settings (ISO, shutter, white balance, focus and zoom), and a warmed-up box. Take it at the start of each session and after any phone re-placement. With the hybrid low-order term, small drifts in level and color between the blank and the leaf frame are absorbed automatically. In linear RAW, a blank can be scaled across shutter times by the exposure-time ratio, though the low-order term makes this unnecessary. It must not be scaled across ISO (SPECTACLE: the naive 1/ISO model errs by more than 5 %, and by up to ×10 at high ISO). In JPEG, a blank must not be scaled at all.

### Cited Findings
- Flat fields are system-specific and sensitive to exposure and temperature changes. Astronomers re-take them each session. — [Wikipedia, Fixed-pattern noise](https://en.wikipedia.org/wiki/Fixed-pattern_noise); [Sonoma State AFH](https://afh.sonoma.edu/?p=1037)
- SPECTACLE, RAW vs JPEG linearity:
  - RAW is highly linear: r ≥ 0.996–0.999 for 99.9 % of pixels.
  - JPEG is not: example pixels gave r = 0.918–0.956.
  - Assuming an sRGB 2.2/2.4 gamma left RMS errors of 7–10 % (iPhone SE), 13–15 % (Galaxy S8) and 19–21 % (Nikon D5300).
  - — [Burggraaff et al. 2019](https://ar5iv.arxiv.org/html/1906.04155)
- SPECTACLE, ISO normalization:
  - A naive 1/ISO model produced systematic errors above 5 %.
  - The iPhone SE clipped at ISO 184 (analog to digital gain transition).
  - The Galaxy S8 appears to use digital gain above ISO 640.
  - At ISO 1840 on the iPhone SE, expected and observed normalization differed by a factor of 10.
  - — [Burggraaff et al. 2019](https://ar5iv.arxiv.org/html/1906.04155)
- SPECTACLE: the optical center of DIY flats shifted relative to sphere flats, giving ~5 % systematic error. In other words, *geometry* changes between the flat and the data produce percent-level errors. — [Burggraaff et al. 2019](https://ar5iv.arxiv.org/html/1906.04155)
- White LEDs need from several minutes to tens of minutes to stabilize after switch-on. One lighting patent states ~20 min "or even more" to reach thermal stability, with color shifting during that time. A test report referenced flux to t = 15 min. — [Search summary of USPTO 9526150 and DOE SSL reports](https://www.energy.gov/sites/prod/files/2018/05/f51/ssl_ast-multi-source-led_2018.pdf) (secondary; see Section 5)

### Inferences
- **Phone placement.** The illumination pattern belongs to the box, but its projection onto pixels depends on phone height (142–172 mm), lateral offset and tilt. The *camera's* vignetting and lens shading belong to the phone and are fixed in pixel coordinates. If the phone moves, the two stop superimposing the same way, so a blank from one placement applied to another leaves errors of roughly the illumination gradient × displacement. Worked example: the box slopes 98→80 % over 135 mm, about 0.13 %/mm. Near the bottom edge the falloff is ~40 % over ~20 mm, about 2 %/mm. A 2 mm shift is therefore ~0.3 % error in the core but ~4 % at the bottom edge. **A fixed phone cradle, and registering the blank to the leaf frame by window corners, matter more than how recent the blank is.**
- **Exposure scaling.**
  - RAW at fixed ISO: B(t2) ≈ B(t1)·t2/t1, given SPECTACLE's linearity. Avoid scaling across ISO.
  - JPEG: the tone curve, possible local tone mapping and adaptive lens shading make scaling invalid. The blank must be shot with identical locked settings.
  - In both cases the hybrid's degree-0 term makes exact scaling unnecessary, provided the shape is unchanged.
- **Suggested cadence.**
  - Per box, one-time: a reference blank on the test phone, for QC of the box.
  - Per session and per phone placement: a fresh blank after warm-up, with the same locked settings.
  - Within a session: no repeat needed if the per-frame degree-0/1 term stays within, for example, ±3 % of 1.0. Flag the frame if it drifts further, since that signals warm-up or a supply problem.
- **Stability test LeafStudio can run with a phone only.** After a cold start, with RAW (or JPEG with AE/AWB locked), shoot a blank every 30 s for 30 min. Plot mean G and B/G in the core and in the bottom band against time. The time to stay within ±0.5 % gives the box's own warm-up time. Repeat after lifting and re-seating the phone to measure the placement term.

### Gaps
- No published stability data exist for opal-acrylic LED-strip lightboxes. Numbers must come from the box's own time-lapse test.
- Whether the CMF Phone 1 shifts lens-shading or optical center between focus distances (142 vs 172 mm) is unknown. Lens breathing could move vignetting slightly; test it by shooting the blank at both heights.

---

## 3. Chromatic nonuniformity (the ~4 % B/G drift): causes, and whether per-channel flat fields are enough

### Takeaway
A 4 % B/G drift across the window has several plausible contributors:
- LED-to-LED phosphor/binning differences and per-LED temperature;
- the angle-dependent color of phosphor-converted LEDs combined with diffuser path length;
- the phone's own color shading, which per-channel lens shading correction only approximately fixes, and in JPEG fixes adaptively.

Per-channel flat fields fully remove it for the **bare diffuser** and to first order for the leaf. A second-order error remains, because each channel's band-averaged leaf transmittance depends on the local illuminant spectrum within that band. That error is expected to be well under 1 % for a 4 % B/G change (inference). JPEG frames add an uncontrolled term if lens shading or AWB differs between the blank and leaf shots.

### Cited Findings
- Lens shading differs by color channel; the attenuation depends on the light spectrum, module geometry, IR-cut filter and sensor. Thin phones have steep chief-ray angles, which worsen color shading. — [USPTO 9781398, lens-shading color correction](https://image-ppubs.uspto.gov/dirsearch-public/print/downloadPdf/9781398); [USPTO 9451187, lens shading calibration](https://image-ppubs.uspto.gov/dirsearch-public/print/downloadPdf/9451187) (patents; descriptive, not validated measurements)
- In phone ISPs the lens-shading mask is pre-calibrated by the manufacturer, but adjusted **per frame** for brightness, gain and white balance. It is applied on raw data before demosaicing. — [Delbracio et al. 2021, Mobile Computational Photography: A Tour](https://arxiv.org/pdf/2102.09000)
- Camera2: the shading map "may depend on the auto-exposure (AE) and AWB statistics". Apps should wait for AE/AWB convergence before using the returned map. — [Android CaptureRequest.SHADING_MODE](https://developer.android.com/reference/android/hardware/camera2/CaptureRequest#SHADING_MODE)
- Camera2: when SENSOR_INFO_LENS_SHADING_APPLIED is true, RAW has "at least some" lens shading correction already applied. Further gains (the lensShadingCorrectionMap) may still be needed to match JPEG/YUV, e.g. a fixed hardware correction on RAW plus dynamic correction after demosaicing. Devices with RAW capability always report this key. — [Android CameraCharacteristics.SENSOR_INFO_LENS_SHADING_APPLIED](https://developer.android.com/reference/android/hardware/camera2/CameraCharacteristics#SENSOR_INFO_LENS_SHADING_APPLIED)
- Cree states the chromaticity shift of an XLamp XB-D is below 0.004 (ccx/ccy) in either direction across its operating temperature range, and that chromaticity depends on temperature much as flux does. — search-result summary of [Cree XLamp Thermal Management (CLD-AP05)](https://www.mouser.lt/pdfDocs/XLampThermalManagement.pdf) and [Cree XLamp test & characterization](https://www.mouser.lt/pdfDocs/xlamp-test-characterization-rev3.pdf) (**not read directly**: the PDF timed out, so treat as unverified)
- Thermal quenching of the phosphor in pc-WLEDs shifts color and reduces output. — [PMC5762889](https://pmc.ncbi.nlm.nih.gov/articles/PMC5762889)

### Inferences
- **Candidate causes, ranked by likely size for this box (all inference, to be tested):**
  1. **LED strip non-uniformity and binning.** Cheap strips mix bins, and a repaired strip section may come from a different reel or bin. This plausibly produces the largest spatial B/G variation, concentrated near the repaired section.
  2. **Angular color of phosphor LEDs.** Blue die emission is more forward-peaked than the yellow phosphor emission, so edge regions seen at oblique angles through the diffuser can be yellower. Opal acrylic reduces but does not remove this.
  3. **Phone color shading.** JPEG lens shading correction removes most of it, but adaptively (above). For RAW it is fixed per device and cancels exactly in the ratio.
  4. **Diffuser thickness or path variation.** Opal acrylic absorbs slightly more blue over longer paths. Likely minor.
- **Diagnostic using only phones:** rotate the phone 180° over the box and re-shoot the blank.
  - If the B/G pattern rotates **with the phone**, it is camera color shading.
  - If it stays **with the box**, it is LED or diffuser.

  Also try a second phone. This separates the causes cheaply.
- **Are per-channel flats enough?** Write the camera signal in channel c as ∫E(λ,x)·T(λ)·S_c(λ)dλ. Dividing by ∫E(λ,x)·S_c(λ)dλ gives a band transmittance weighted by E(λ,x)·S_c(λ). If E's *shape within the band* changes across the window, the weighting changes.
  - With a 4 % B/G change (mostly a blue-die vs phosphor balance shift), the within-band shape changes mainly in the blue/green overlap region. The effect on a leaf's G-band transmittance is likely a fraction of a percent. The red edge (~680–720 nm) is steep, so the R channel could be more sensitive if the phosphor's red tail varies.
  - For flat-field purposes per-channel is adequate. It cannot be made "exact" without spectral data, which is a stated constraint.
- **JPEG-specific failure.** If AWB re-estimates between the blank and the leaf shot (the leaf changes the scene average toward green), the JPEG's per-channel gains and its AWB-dependent shading map both change. This produces exactly the "different white balance a minute apart" symptom, and a blank-only correction would carry the error straight into transmittance. The in-frame fitted surface, or the hybrid's degree-0 per-channel term, cancels the global part of that change. That is a real advantage of the current in-frame approach.

### Gaps
- No source gives the angular CCT variation of typical SMD white LEDs behind opal acrylic. Measure it with the rotate test.
- I could not confirm whether DngCreator embeds the lens shading map as a DNG GainMap opcode, nor whether leafcal's DNG reader applies such opcodes. If it reads the bare CFA, vignetting is uncorrected but cancels in the ratio, which is fine. **Verify in code.**

---

## 4. Phone ISP problems (AWB, lens shading correction, local tone mapping) and the Camera2 controls that lock them, with support

### Takeaway
A ratio (transmittance) measurement needs every stage between the sensor and the file to be **identical in the reference and the leaf exposure**, and ideally per-channel linear:
- **RAW (DNG)** meets this almost by construction, because the white-balance gains and color matrix are not applied to the data. Use it whenever available.
- **JPEG** needs AE lock (or manual ISO/shutter), AWB lock or manual gains, and, where supported, SHADING_MODE_OFF plus a linear TONEMAP_MODE_CONTRAST_CURVE.

Support is reliable only on Camera2 FULL/LEVEL_3 devices (MANUAL_POST_PROCESSING). Many budget phones are LIMITED, so the app must query and log capabilities and degrade gracefully. Even with locked white balance, a JPEG ratio is not a pure per-channel ratio, because the color correction matrix mixes channels. JPEG transmittance should be labeled lower-grade.

### Cited Findings
- CONTROL_AWB_LOCK: when true, "the AWB algorithm is locked to its latest parameters, and will not change color balance settings until the lock is set to false". The lock only matters in AUTO AWB mode. Some LEGACY devices may not support it, and override it to OFF. — [Android CaptureRequest.CONTROL_AWB_LOCK](https://developer.android.com/reference/android/hardware/camera2/CaptureRequest#CONTROL_AWB_LOCK)
- Recommended route from auto to manual AWB without a jump: lock AWB → wait for the first locked result → copy its settings into a manual (AWB OFF) request. — [Android CaptureRequest.CONTROL_AWB_LOCK](https://developer.android.com/reference/android/hardware/camera2/CaptureRequest#CONTROL_AWB_LOCK)
- COLOR_CORRECTION_MODE TRANSFORM_MATRIX uses app-supplied COLOR_CORRECTION_GAINS [R, Geven, Godd, B] and COLOR_CORRECTION_TRANSFORM (3×3). When AWB is enabled, the AWB routine overrides these; when AWB is disabled, the app controls the color mapping. Gains in [1.0, 3.0] are guaranteed not to clip. These keys are FULL-capability. From API 36, available modes must be checked in colorCorrection.availableModes. — [Android CaptureRequest COLOR_CORRECTION_*](https://developer.android.com/reference/android/hardware/camera2/CaptureRequest#COLOR_CORRECTION_MODE)
- Devices with MANUAL_POST_PROCESSING always support AWB mode OFF and aberration-correction OFF. MANUAL_SENSOR and MANUAL_POST_PROCESSING are guaranteed on FULL devices. LIMITED devices may advertise any subset, including none. — [Android CameraCharacteristics](https://developer.android.com/reference/android/hardware/camera2/CameraCharacteristics); [AOSP camera versioning](https://source.android.com/devices/camera/versioning)
- SHADING_MODE: OFF means "no lens shading correction is applied". FAST and HIGH_QUALITY apply it. The key is optional (may be null) and FULL-capability, with available values in shading.availableModes. — [Android CaptureRequest.SHADING_MODE](https://developer.android.com/reference/android/hardware/camera2/CaptureRequest#SHADING_MODE)
- STATISTICS_LENS_SHADING_MAP_MODE = ON returns the map actually applied to that capture; ON is always supported on RAW-capable devices. — [Android CaptureRequest.STATISTICS_LENS_SHADING_MAP_MODE](https://developer.android.com/reference/android/hardware/camera2/CaptureRequest#STATISTICS_LENS_SHADING_MAP_MODE)
- TONEMAP_MODE supports CONTRAST_CURVE (app-supplied tonemap.curve), GAMMA_VALUE (OUT = IN^(1/γ)) and PRESET_CURVE (sRGB or Rec.709). FAST and HIGH_QUALITY may apply "advanced gamma mapping and color enhancement". — [Android CaptureRequest.TONEMAP_MODE](https://developer.android.com/reference/android/hardware/camera2/CaptureRequest#TONEMAP_MODE)
- I found no public survey of the share of Android devices at each Camera2 hardware level. — [AOSP camera versioning](https://source.android.com/devices/camera/versioning) (defines the levels only)
- Phone JPEGs are strongly nonlinear: sRGB-gamma inversion leaves 7–21 % RMS error (SPECTACLE). The iPhone SE's internal vignetting model left 5.9 % RMS residual. — [Burggraaff et al. 2019](https://ar5iv.arxiv.org/html/1906.04155)
- In-camera color pipelines interpolate between two preset characterization matrices by estimated color temperature. A recent (2025) preprint argues this 1D interpolation breaks down under LED lighting. — [Tedla et al., arXiv 2511.17133 (recent)](https://arxiv.org/html/2511.17133v1); [Karaimer & Brown, CVPR 2018](https://openaccess.thecvf.com/content_cvpr_2018/papers/Karaimer_Improving_Color_Reproduction_CVPR_2018_paper.pdf)

### Inferences
- **How each ISP stage breaks the ratio in JPEG:**
  - **AWB:** changes the per-channel gains between shots. This cancels only if locked, or if the reference is in the same frame (the fitted surface, or the hybrid's degree-0 term).
  - **AE:** changes the level; cancels the same way.
  - **Adaptive lens shading correction:** changes a spatial gain map between shots, depending on AE/AWB statistics, which the leaf alters. It does **not** cancel with a blank from another shot. Partial mitigation: AE/AWB lock, or SHADING_MODE_OFF.
  - **CCM:** mixes channels. For a neutral diffuser and a green leaf, the post-CCM ratio is not the per-band ratio. This biases R and B transmittance of green leaves, possibly by several percent; size unknown without testing.
  - **Tone curve and local tone mapping / HDR:** the curve is invertible only if global and known. Local tone mapping makes output depend on the neighbourhood, so a dark leaf on a bright diffuser gets brightened locally. This is fatal for transmittance values, and there is no universal Camera2 switch beyond CONTRAST_CURVE and turning off scene and HDR modes.
- **Recommended capture recipe, in order of preference:**
  1. **RAW (DNG)** with manual ISO and shutter (MANUAL_SENSOR), no clipping, black-level subtracted, and the same settings for blank and leaf. White balance is irrelevant to the data. The CCM can come later from a target if needed.
  2. **JPEG on a FULL / MANUAL_POST_PROCESSING device:**
     - manual ISO and shutter;
     - AWB OFF with fixed COLOR_CORRECTION_GAINS, plus COLOR_CORRECTION_TRANSFORM = identity if accepted (this approximates per-channel linear output);
     - SHADING_MODE_OFF if listed;
     - TONEMAP_MODE_CONTRAST_CURVE with a linear curve [(0,0),(1,1)], so the pipeline needs no sRGB inversion;
     - turn off noise reduction, edge enhancement and HDR scene modes.
  3. **JPEG on LIMITED devices:** AE and AWB lock after convergence on the **bare** box, then capture blank and leaf without unlocking. Rely on the in-frame degree-0/1 term. Label results "JPEG-grade".
- **Log the capabilities.** The app should write the hardware level, the capability list, shading/tonemap/AWB modes actually applied (from the CaptureResult), SENSOR_INFO_LENS_SHADING_APPLIED and the applied lens-shading map into each session's metadata. That makes cross-phone results auditable.
- **"Two shots a minute apart had different white balance"** is direct evidence that AWB was not locked for that test, or that the lock did not survive re-binding (e.g. the HighResCaptureEngine unbind/rebind path, or app restart). Verify by reading CONTROL_AWB_STATE and COLOR_CORRECTION_GAINS from the CaptureResult of both frames.

### Gaps
- I could not retrieve, and so cannot confirm, the CameraCharacteristics text on whether MANUAL_POST_PROCESSING guarantees TONEMAP CONTRAST_CURVE and SHADING_MODE OFF, or the minimum TONEMAP_MAX_CURVE_POINTS. My recollection, **unverified**, is that MANUAL_POST_PROCESSING guarantees CONTRAST_CURVE with ≥64 curve points, and that shading OFF is required only with MANUAL_POST_PROCESSING or RAW. Check https://developer.android.com/reference/android/hardware/camera2/CameraCharacteristics#SHADING_AVAILABLE_MODES and #TONEMAP_AVAILABLE_TONE_MAP_MODES.
- No source quantifies the CCM-induced bias on per-channel ratios for green leaves.
- The CMF Phone 1's Camera2 hardware level and capabilities are unknown. Query them on-device.
- Vendors' local tone mapping can persist despite Camera2 settings on some devices. No systematic source was found.

---

## 5. LED-specific issues: warm-up drift, temperature dependence, PWM flicker, supply sag

### Takeaway
White phosphor LEDs lose output as they heat, and the color also shifts slightly. Settling takes ~15–20 min (some sources say longer). Typical flux temperature coefficients are about −0.2 to −1 %/°C, and chromaticity shift is small (below 0.004 in ccx/ccy over the full range, per Cree; unverified). A 3D-printed enclosure with strips on plastic will heat slowly, so **warm up ≥15–20 min**, and verify with the box's own phone time-lapse. PWM dimming produces rolling-shutter banding unless the exposure spans a whole number of PWM periods. A constant-current or undimmed (100 % duty) supply avoids it. Supply sag maps directly onto flux and must be held constant.

### Cited Findings
- White LEDs generally need "several minutes to tens of minutes" to stabilize. One patent states ~20 min or more to reach thermal stability, with color shifting meanwhile. A DOE-linked lamp test referenced flux to t = 15 min. One journal article claims "several hours" for LED lamps to fully stabilize. — [USPTO 9526150 (LED calibration standard)](https://image-ppubs.uspto.gov/dirsearch-public/print/downloadPdf/9526150); [DOE SSL multi-source LED report 2018](https://www.energy.gov/sites/prod/files/2018/05/f51/ssl_ast-multi-source-led_2018.pdf); [JMSA article](https://jmsa.journals.ekb.eg/article_422906_d06b30139633be6e38597ace209e766d.pdf) (sources conflict; the "hours" figure may refer to full thermal and aging stability)
- Typical white-LED flux temperature coefficients are about −0.2 to −1.0 %/°C; one study measured −0.62 %/°C. — [UMYU Scientifica article](https://publications.umyu.edu.ng/scientifica/index.php/usci/article/view/615/816) (small journal; moderate confidence). Red LEDs reach about −1.0 to −1.7 %/°C. — [SCORPIO-2 calibration system, arXiv 1711.03569](https://arxiv.org/pdf/1711.03569)
- Cree: flux drops as junction temperature rises and recovers when cooled. Measurements more than 25 ms after switch-on already read low due to junction self-heating. Chromaticity shift is below 0.004 across the operating range (XB-D). — search summary of [Cree CLD-AP05](https://www.mouser.lt/pdfDocs/XLampThermalManagement.pdf) and [Cree test/characterization](https://www.mouser.lt/pdfDocs/xlamp-test-characterization-rev3.pdf) (unverified, PDF not opened)
- Manufacturer temperature coefficients vary between LEDs, so per-device characterization is advised. — [USPTO 8446108](https://image-ppubs.uspto.gov/dirsearch-public/print/downloadPdf/8446108)
- Rolling-shutter sensors sample each row at a different time, so PWM-driven LEDs cause banding. The fix is an exposure equal to a whole number of PWM cycles, with banding worse at short exposures and low duty cycles. — [ENTTEC, Why do LEDs flicker on camera](https://support.enttec.com/pixel/pixel-general-knowledge/why-do-leds-flicker-on-camera) (vendor); [Imatest EI2020, sampling flicker](https://www.imatest.com/wp-content/uploads/2020/03/Describing_Sampling_flicker_Talk_EI2020-1.pdf); [RIFLE, arXiv 2509.24644 (recent)](https://arxiv.org/pdf/2509.24644)

### Inferences
- **Magnitude for LeafStudio.** If strip temperature rises 10–25 °C from cold to steady state (plausible for an enclosed strip under acrylic; not measured), the expected flux drop is ~2–25 % using −0.2 to −1 %/°C, most likely a few percent to ~10 %. The drop is mostly uniform, so the in-frame degree-0 term absorbs it. Non-uniform heating, though (strip ends vs middle, the repaired section), changes the *shape*, which a cold blank applied to a warm leaf frame would not fix. **Warm-up therefore matters more for blank-based correction than for the fitted surface.**
- **Color drift.** A 0.004 chromaticity shift equals roughly a percent-level change in B/G. This is comparable to the measured 4 % spatial drift only if temperatures differ strongly across the window. Supply-related and temperature-related color drift are handled by the per-channel degree-0 term.
- **Warm-up recommendation.** Switch the box on ≥20 min before the blank and keep it on through the session. Confirm with the phone time-lapse in Section 2 and set the box-specific number from the plateau. If the core mean changes by less than 0.5 % per 5 min, it is warm.
- **PWM test with a phone.** Shoot the blank at the shortest manual shutter (e.g. 1/4000 s). Horizontal bands mean PWM.
  - If PWM is present, use shutter times that are integer multiples of the PWM period: e.g. 1/250 s or longer for a 1 kHz driver; 1/100 or 1/120 s for mains-derived ripple. Alternatively run at 100 % duty.
  - QC check: the row-mean of the bare diffuser, after flat-fielding, should show no periodic component above ~1 %.
- **Supply sag.** USB power banks and wall adapters vary in voltage under load and with battery state. An LED strip with only series resistors changes its current, and hence flux, steeply with supply voltage. Use a constant-current driver or a regulated supply, and avoid powering from the phone. The in-frame degree-0 term absorbs slow sag but not sag between the blank and leaf exposures if those are in separate shots without it.

### Gaps
- No manufacturer data exist for the specific (unknown-brand) LED strips used. Their temperature coefficient, binning and PWM frequency are unknown and must be measured.
- I could not open the Cree, Lumileds or Nichia notes directly, so the chromaticity-shift figure is unverified.

---

## 6. Does dividing by the diffuser give "white balance" in the colorimetric sense? (von Kries diagonal vs full calibration; comparing leaves across phones)

### Takeaway
Dividing by the bare diffuser per channel is a **diagonal (von Kries-type) normalization** in the camera's own RGB. It guarantees only that the diffuser, and any spectrally neutral object, comes out as (1, 1, 1). For transmittance it is exactly the right operation to get a **camera-band transmittance**: the leaf's spectral transmittance weighted by (illuminant × that phone's channel sensitivity). It is not white balance in the colorimetric sense, and it is not phone-independent. Two phones with different spectral sensitivities give different R/G/B transmittances for the same leaf, even with perfect flat fields. Cross-phone comparability needs a characterization step (a colour correction matrix from transmissive patches, or spectral-sensitivity data), not a better flat field. This confirms the working answer to the professor's challenge, with one refinement: the diffuser does fix the **white point**, which is what makes it a valid transmittance reference. Gray steps fix tone linearity, which RAW already has. Coloured patches fix inter-phone band differences and channel crosstalk.

### Cited Findings
- A diagonal correction matrix "guarantees only that neutral, or achromatic, scene materials … are corrected", which is why it is called white balance rather than colour balance. — [Rowlands 2020, Color conversion matrices in digital cameras: a tutorial, Opt. Eng. 59(11)](https://www.spiedigitallibrary.org/journals/optical-engineering/volume-59/issue-11/110801/Color-conversion-matrices-in-digital-cameras-a-tutorial/10.1117/1.OE.59.11.110801.pdf); [Cheng et al., ICCV 2015, Beyond White](https://openaccess.thecvf.com/content_iccv_2015/papers/Cheng_Beyond_White_Ground_ICCV_2015_paper.pdf)
- Diagonal correction works acceptably for some illuminants (e.g. daylight), but has "long been known to be incorrect" while remaining the de facto method. A full 3×3 colour balance does better. — [Cheng et al. ICCV 2015](https://openaccess.thecvf.com/content_iccv_2015/papers/Cheng_Beyond_White_Ground_ICCV_2015_paper.pdf)
- A separate characterization matrix maps camera raw to CIE XYZ. Karaimer & Brown report a mean angular error of 3.10° for the standard WB + interpolated-matrix pipeline, against ~0.3° for full colour balance. Angular error is not ΔE. — [Karaimer & Brown, CVPR 2018](https://openaccess.thecvf.com/content_cvpr_2018/papers/Karaimer_Improving_Color_Reproduction_CVPR_2018_paper.pdf)
- SPECTACLE found strong differences between camera models in spectral response and calibration, and argues standardized calibration is needed for interoperability between devices. — [Burggraaff et al. 2019](https://ar5iv.arxiv.org/html/1906.04155)

### Inferences
- **Formal statement.** T_c = ∫E(λ)T_leaf(λ)S_c(λ)dλ / ∫E(λ)S_c(λ)dλ. This is a well-defined, physically meaningful band-averaged transmittance with no colorimetric content: no observer and no XYZ. Comparing it with integrating-sphere literature spectra requires the phone's S_c(λ) and the box's E(λ), or an empirical mapping from transmissive patches of known spectrum. (Inter-reflection biases are covered by another researcher.)
- **Across phones.**
  - The G band of most phones is broadly similar, so G-band transmittance should agree to within a few percent.
  - R is where phones differ most. Its long-wavelength cut-off at the IR filter, against the leaf's steep red-edge rise at ~700 nm, makes R-band leaf transmittance highly sensitive to IR-cut placement; expect large inter-phone differences in R (inference, not quantified).
  - Report per-phone, and do not pool R values across phones without characterization.
- **Gray card vs diffuser.** In reflective photography a gray card supplies a neutral white-point and exposure reference. In a backlit transmittance setup, the bare diffuser plays exactly that role, and in-frame, which is better. ColorCheckers or IT8 targets are for the *matrix*, a different problem than the flat field. A transmissive ND step wedge checks the *tone curve*, needed for JPEG; for RAW it only confirms linearity.

### Gaps
- No ΔE comparison of diagonal vs full matrix for transmissive leaf-like spectra was found.
- I found no published data on inter-phone spread of R-band leaf transmittance.

---

## 7. Assessment of the current LeafStudio approach, and recommendations ranked by value for effort

### Takeaway
The current design (in-frame per-channel division by a fitted surface, iterated) is sound in principle and has one real strength: it cancels per-shot AE and AWB changes because the reference is in the same frame. Its weaknesses:
- a global degree-2/4 polynomial cannot model the measured bottom-edge falloff, and extrapolates poorly under large leaves;
- the fit-RMS QC does not measure error under the leaf;
- the 0.85 threshold misclassifies dim bare diffuser near the falloff;
- JPEG captures are exposed to adaptive lens shading, the CCM and local tone mapping.

The highest-value fix is the hybrid "blank × degree-0/1 in-frame residual", combined with a warmed-up box, a fixed phone placement and locked or RAW capture. (All ranking below is inference built on the cited findings above.)

### Cited Findings
- Hybrid flats (fine structure from one source, large-scale shape or level from another) are standard practice at ESO OmegaCAM. — [ESO OmegaCAM flat QC](https://www.eso.org/qc/OMEGACAM/qc/flat_QC1.html)
- Measured phone flat fields reach about 0.5 % RMS, and per-pixel maps are needed only below 1 %. — [Burggraaff et al. 2019](https://ar5iv.arxiv.org/html/1906.04155)
- RAW is linear and JPEG is not (7–21 % gamma-model error). — [Burggraaff et al. 2019](https://ar5iv.arxiv.org/html/1906.04155)

### Inferences

**Do now (before 2026-12-18), roughly in value/effort order:**
1. **Warm-up rule.** Box on ≥20 min before the blank or any measurement; put this in the shipped instructions and an in-app reminder or timer. *Effort: minutes.*
2. **Hybrid correction as the default when a blank exists.** T = I / (B · P_c), with P_c a per-channel degree-0 (optionally plane) fit of I/B over bare diffuser. Keep the polynomial-only path as the fallback. Add QC on P_c: |P_c − 1| > 3 % WARN, since it implies drift or a different exposure; G-normalized P_B/P_G differing from 1 by > 2 % WARN (white-balance change). *Effort: small code change in leafcal.py and its Kotlin port.*
3. **Blank capture protocol.** Same phone and cradle position, same locked ISO, shutter, white balance, focus and zoom. Shoot 4–8 blanks and average them (reduces noise). Register to the leaf frame using the detected window corners. Re-take after any phone re-seating. *Effort: procedure and a little UI.*
4. **Handle the bottom falloff band without a blank.** Exclude the bottom ~15 % (or wherever the blank falls below ~70 % of median) from the analysis window, or flag leaves that intrude there. Do not let the 0.85 threshold classify that dim band as leaf. *Effort: small.*
5. **Prefer RAW whenever the phone supports it.** Black-level subtract and use the same settings for blank and leaf. Label JPEG-derived transmittance as lower grade in the export. *Effort: mostly existing app support.*
6. **For JPEG, lock AE and AWB on the bare box (lock, then copy to manual), and keep the lock across blank and leaf.** Read back CONTROL_AWB_STATE and COLOR_CORRECTION_GAINS from both CaptureResults and refuse or flag the pair if gains differ. This directly addresses the "different white balance a minute apart" observation. *Effort: small to moderate.*
7. **Log Camera2 capabilities and the applied modes in session metadata:** hardware level, capabilities, shading mode, tonemap mode, AWB mode and gains, SENSOR_INFO_LENS_SHADING_APPLIED. *Effort: small.*
8. **Two 5-minute box QC tests on each shipped box,** using the test phone:
   - (a) PWM check: shortest shutter, look for bands.
   - (b) Rotate-phone-180° blank, to see whether the B/G drift belongs to the box or the camera.

   Record the results with each box.

**Later / research-grade:**
- On FULL devices: SHADING_MODE_OFF, AWB OFF with fixed gains and identity transform, linear CONTRAST_CURVE tonemap. This yields near-linear per-channel JPEG/YUV and removes adaptive lens shading.
- A warm-up and placement stability study (30-min time-lapse; re-seat ×5), giving measured error budgets per box.
- Held-out validation of the fitted-surface model: synthetic leaf masks on blank frames, error measured inside the mask vs mask size and position. Set the fit-RMS thresholds from that, not from the bare-pixel RMS.
- A spline or physically-shaped surface model for no-blank operation, only if the held-out test shows the polynomial fails in the core region.
- Cross-phone characterization (CCM or band-mapping from transmissive patches), for comparing leaves across phones (other researchers' scope).
- Hardware: a constant-current LED driver, a better-binned strip or a thicker or double diffuser to reduce the edge falloff. Physically fixing the falloff is worth more than modelling it.

**Current steps that are wrong or risky:**
- Step 3, polynomial degree 4 near the falloff: risky (ringing and extrapolation).
- Step 5, 0.85 threshold: wrong in the falloff band.
- QC "fit RMS": measures the wrong region.
- Step 6, blank replacing the fit outright: risky without a per-frame level/colour term, because it inherits every exposure, AWB, LED or supply change between the two shots.
- Step 1, inverse sRGB for JPEG: an approximation with 7–21 % RMS error per SPECTACLE. Acceptable only because the ratio partly cancels it, and only near the diffuser level.

### Gaps
- None of the thresholds proposed above (3 %, 2 %, 70 %, 20 min) come from a standard. They are engineering starting points to be replaced by the box's own measured numbers.
