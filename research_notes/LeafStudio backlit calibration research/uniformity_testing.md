# Lightbox uniformity: phone-only test protocol, metrics, thresholds and design fixes

Scope: how to measure and improve the luminance and colour uniformity of the LeafStudio backlit diffuser using only phone cameras, and how much nonuniformity the software flat field can absorb.

Hardware facts used below come from the repo's `hardware/README.md` (not re-derived): 11 COB LED strips (8 mm wide, 320 LED/m, 4000 K) run **along** the box (y direction), **12.5 mm pitch** (outermost strips at x = ±62.5 mm), each 150 mm long (y −54.7…95.7 mm). They sit about **23 mm under a 2 mm opal acrylic sheet**. The lit window is 135 × 145 mm. An angled "Reflective Panel" sits at the handle end, under the edge of the diffuser frame. Power comes from a 9 V battery through boost converter(s), with two boards each feeding about half the strips. The light is on only while the box is shut (about 20 s per capture). **The phone is clamped to the lid, so box and phone cannot be rotated relative to each other without taking the phone out of the clamp.** That constrains the separation methods in Q2.

---

## Q1. Standard uniformity metrics, definitions, which suit a measurement lightbox, and typical thresholds

### Takeaway
No standard sets a numeric uniformity limit for imaging lightboxes. The industry de facto is a 9-region (or 9/13-point) **min/max** ratio on a linear image, and good commercial test lightboxes score **90–95 %**. Display and x-ray viewbox practice puts acceptable nonuniformity at roughly **≤ 15–20 %**. For LeafStudio, report a small set of metrics on a gridded linear map: 9-region min/max, U0 = min/mean, P5/P95, CV and maximum gradient (%/mm). Use **≥ 0.80 (P5/P95 and 9-region min/max) inside a defined usable window** as the ship gate, and **≥ 0.90** as the design target for the next hardware revision.

### Cited Findings
- **VESA FPDM / display 9-point uniformity** is defined as L_min/L_max over 9 sample points. VESA "9pt colour nonuniformity" is the largest colour difference between any two of the 9 points. This comes from a patent describing the VESA method, not the standard text. — [USPTO 8208018](https://image-ppubs.uspto.gov/dirsearch-public/print/downloadPdf/8208018)
- A backlight patent says the VESA FPDM 9-point sampling is used with a uniformity threshold of **> 85 %**, i.e. at most 15 % nonuniformity. This is a secondary patent statement and I could not confirm it in the FPDM text. — [USPTO 8523419 (3M thin hollow backlights)](https://image-ppubs.uspto.gov/dirsearch-public/print/downloadPdf/8523419)
- 13-point grids are also VESA-defined, using the same min/max-of-13-points ratio. Vendors list 5-, 9-, 13- and 25-point grids under VESA FPDM 2.0 and ICDM IDMS. A 9 or 13-point sample can miss nonuniformity between the points. — summarised from [USPTO 8208018](https://image-ppubs.uspto.gov/dirsearch-public/print/downloadPdf/8208018) and [Mobile Pixels](https://www.mobilepixels.us/pages/what-is-uniformity-testing) (vendor page, low weight). The IDMS document is at [ICDM IDMS v1.03b (copy)](https://www.digitec.ch/MWS/Release/editorial/LG_vs_Samsung_IDMS_1_03b/IDMSv1p03b.pdf). I did not extract its normative uniformity text.
- **Imatest lightbox method** (the closest thing to a lightbox standard): Imatest says it developed its own method because it was "not aware of any relevant standards". The method is a raw capture with a low-vignetting 100 mm macro lens at f/8, converted to linear (gamma 1). The crop sits just inside the lit area, and steep edge falloff may be omitted. It uses **9 regions** (centre, 4 sides, 4 corners), each 10 % of the crop's width and height, with non-centre regions inset 5 % from the boundary. **Uniformity = 100 % × (1 − (max − min)/max)**, which equals min/max. Measured values: ITI LED lightbox **95.2 %**, Artograph 950 / 930 **78.5 % / 77 %**, GTI GLX-30 **70.1 %**, GL-16e **63.6 %**, GLE-12e **65.8 %**. As a control, the ITI box imaged from ≤ 1 cm away read **98.75 %**. The lightbox filled about the central 30 % of the frame so that camera vignetting was insignificant. — [Imatest KB: Lightbox Uniformity Comparison](https://imatest.atlassian.net/wiki/spaces/KB/pages/11415453872/Lightbox+Uniformity+Comparison)
- Imatest specifies its own LED Lightbox at **95 % (90 % in NIR)** and its LED Light Panel at **90 %**. These are vendor claims. — [Imatest uniform light sources](https://www.imatest.com/products/uniform-light-sources/), [Imatest LED Light Panel info sheet (2025, recent)](https://imatest.com/wp-content/uploads/2025/02/Imatest-LED-Light-Panel_Info-Sheet.pdf)
- **X-ray film viewboxes:** IPEM (2005) recommends **≤ 20 %** luminance nonuniformity (luminance 1500–3000 cd/m²). The CEC limit is **≤ 30 %**. — tabulated in a Slovenian QC article, [dlib.si](https://dlib.si/stream/URN:NBN:SI:DOC-GUP1JGZK/87a7e062-0c7d-4bf9-951b-6580172fd8f0/PDF). Another study uses **(Cmax − Cmin)/(Cmax + Cmin) × 100**, a different formula. — [Radiographic viewing conditions at Johannesburg Hospital (PMC3097709)](https://www.ncbi.nlm.nih.gov/pmc/articles/PMC3097709/). Note that the formulas differ between sources, so a quoted "20 %" depends on which one is used.
- **IES/CIE/EN lighting practice** defines **U0 = E_min/Ē** (min over average) in the task area. EN 12464-1 requires U0 ≥ 0.40 in the immediate surround, and task-area values come from the standard's tables. — [Trilux](https://trilux.com/en/lighting-practice/indoor-lighting/quality-criteria-of-lighting/illuminance/uniformity-of-illuminance), [Fagerhult](https://fagerhult.com/knowledge/light-planning/en-12464-1/calculation-areas/relationship-between-calculation-areas). Office task values of 0.6–0.8 come from a secondary blog only. — [Logos Lighting](https://logoslighting.com/blog/how-to-calculate-uniformity-of-lighting)

### Inferences
- **Recommended metric set for LeafStudio.** Compute it on a linear relative-luminance map: green channel, or Y = 0.2126R + 0.7152G + 0.0722B after linearization. Median-filter the map with a 2–3 mm kernel to suppress noise and dust, and resample to a ~2 mm grid. Then report:
  1. **9-region min/max** (Imatest geometry), for comparability with commercial lightboxes.
  2. **U0 = min/mean** over the usable window. It is the most sensitive metric to a dark band or edge.
  3. **P5/P95**, which the project already uses. It is robust to dust and specks, which pure min/max is not.
  4. **CV = σ/mean**, a single global number that is good for tracking drift.
  5. **Max |gradient| in %/mm**. Not standard, but it drives the flat-field registration error (see Q6).
  6. **Usable-window area** as a percentage of the lit window (see Q6).
- **Ship gate (2026-12-18), proposed by me and not from a standard.** Inside the usable window (inset ≥ 10 mm from the frame and excluding the masked bottom zone): P5/P95 ≥ 0.80, 9-region min/max ≥ 0.80, no grid cell below 0.70, and max gradient ≤ 1 %/mm. The current box measures about 0.78 core P5/P95, which sits right at this line, so expect a marginal pass or fail until the slope is fixed. Design target for the next revision: ≥ 0.90 min/max over ≥ 90 % of the window, matching commercial LED lightboxes.
- **Do not use EN 12464 U0 ≥ 0.4.** It is a comfort criterion for rooms, far too lax for a radiometric reference.
- **Min/max versus min/mean:** min/max is always ≤ min/mean. Always state which one is quoted. The project's "98 % → 80 %" description is a min/max-type number of about 0.82 over the core, ignoring the bottom zone.

### Gaps
- I could not read the normative VESA FPDM 2.0, ISO 9241-305 or IEC 62341 text. Their exact point layouts, including the 13-point inset positions, and any pass limits are unverified. The > 85 % figure is from a patent, not the standard.
- I found no published uniformity specification for scientific transmission light tables, such as gel-documentation transilluminators, as distinct from photo lightboxes.

---

## Q2. Using a phone camera as an imaging luminance meter: linearity, separating camera vignetting from box nonuniformity, bracketing, RAW vs JPEG, realistic accuracy

### Takeaway
Phones are poor **absolute** luminance meters. The best of several high-resolution phones had about 17 % error, mainly from spectral mismatch to V(λ). But they are good **relative** meters for a single-spectrum source after linearization. RAW is linear (pixel r ≥ 0.996), while JPEG is not, and a fixed gamma 2.2/2.4 leaves 7–21 % RMS error. The camera's own vignetting is large (flat-field factors of 1.4–2.4×). It can be modelled to about 1.5 % RMS with an integrating sphere, or about 4–5 % RMS with DIY sources. So the box-only uniformity must be separated from the camera. With care, expect about **±2–3 % accuracy on relative uniformity** from RAW and about **±5 %** from JPEG with locked exposure.

### Cited Findings
- **Absolute photometry is poor.** In a smartphone luminance pilot study, the best device had about **17 % minimum error**, mainly from "unfavourable spectral sensitivity". None of the phones tested was suitable as a universal luminance camera. — [Photometric Testing of High-Resolution Digital Cameras from Smartphones — A Pilot Study, Sensors 2024 (PMC11548313)](https://www.ncbi.nlm.nih.gov/pmc/articles/PMC11548313/)
- **HDR from phones calibrated with a lux meter** had about 7 % average error, and vignetting made the field of view beyond about 100° useless (fisheye attachment). — [IIHS: Luminance measurements using smartphone cameras](https://iihs.co.in/knowledge-gateway/luminance-measurements-using-smartphone-cameras/)
- **RAW is linear and JPEG is not** (Burggraaff et al., *Optics Express* 2019). In RAW, 99.9 % of pixels have Pearson r ≥ 0.997 (iPhone SE) and ≥ 0.996 (Galaxy S8). JPEG pixels all fall below r = 0.980 (example pixel: 0.956 and 0.918). Fixed γ = 2.2/2.4 models left **RMS deviations > 7–21 %**, and the best-fit gamma varied by pixel, camera and band. — [Burggraaff et al., arXiv:1906.04155 (ar5iv HTML)](https://ar5iv.arxiv.org/html/1906.04155)
- **Phone vignetting** (same paper): maximum flat-field correction factors were **2.42 (iPhone SE), 2.03 (iPhone 6S), 1.43 (Galaxy S8)**. The authors fitted the DNG seven-parameter radial model (polynomial r²…r¹⁰ plus optical centre). Model residuals were **1.4–3.1 % RMS**, or ≤ 0.7 % after smoothing. Fixed-aperture phones need only one measurement. The iPhone's internal correction differed from the authors' sphere-based model by **5.9 % RMS**. — [ar5iv 1906.04155](https://ar5iv.arxiv.org/html/1906.04155)
- **DIY flat-field accuracy** (Galaxy S8 compared with a sphere): overcast sky **4 %**, sun through a paper diffuser **4 %**, monitor through a paper diffuser **5 % RMS**. Most of the error came from a mis-estimated optical centre (about 5 % systematic). Replicate monitor sets varied by **3 % RMS**. The authors recommend dithering and rotating the camera during capture, and keeping objects near the optical centre, since SNR falls toward the edges as g^-1/2. — [ar5iv 1906.04155](https://ar5iv.arxiv.org/html/1906.04155)
- **Calibrated phone RAW in field radiometry** reached about **10 % absolute** accuracy per RGB band but about **2 % in band ratios**, with up to 40 % systematic differences between cameras. — [Frontiers in Remote Sensing 2022, 10.3389/frsen.2022.940096](https://www.frontiersin.org/journals/remote-sensing/articles/10.3389/frsen.2022.940096/pdf)
- **Android RAW keeps the lens shading as metadata.** The OS supplies a lens-shading map (Camera2 `LensShadingMap`, 4 × N × M floats). DngCreator embeds it as **GainMap opcodes in OpcodeList2**, applied per CFA channel before demosaic, so the raw pixel data itself is uncorrected. Some files instead use FixVignetteRadial and/or an OpcodeList3 GainMap, which is applied after demosaic. Shading is colour-dependent and can be asymmetric (OIS shifts it). — [Android LensShadingMap](https://developer.android.com/reference/android/hardware/camera2/params/LensShadingMap), [AOSP DngUtils.cpp](https://android.googlesource.com/platform/frameworks/av/+/07a9e54/media/img_utils/src/DngUtils.cpp), [pixls.us: Smartphone DNGs and lens shading](https://discuss.pixls.us/t/smartphone-dngs-and-lens-shading/24858), [pixls.us: DNGs with embedded GainMap](https://discuss.pixls.us/t/looking-for-samples-smartphone-dngs-with-embedded-gainmap/27296)
- **Shift-based self-calibration:** Kuhn, Lin & Loranz (1991, *PASP* 103, 1097) recover the detector gain (flat field) from a set of mutually shifted images of a static scene, without a uniform source. It is routinely used for solar telescopes. More images and a more stable scene give a better flat. — [Kanzelhöhe Observatory instruments paper (arXiv 2111.03176)](https://arxiv.org/pdf/2111.03176), [record of the 1991 paper](https://data.zhenzhi.com/details/1/988018732)
- **Two-image vignetting estimation:** a patent estimates camera vignetting from two calibration images taken from the same viewpoint under slightly different illumination, without assuming a shape. — [USPTO 10504239](https://image-ppubs.uspto.gov/dirsearch-public/print/downloadPdf/10504239)
- Imatest avoided camera vignetting by imaging the box with a low-vignetting macro lens at f/8 and having the box fill only the central ~30 % of the frame. — [Imatest KB](https://imatest.atlassian.net/wiki/spaces/KB/pages/11415453872/Lightbox+Uniformity+Comparison)

### Inferences
- **What is actually measured.** Every LeafStudio photo contains *box nonuniformity × camera relative illumination (vignetting residual after the ISP's lens-shading correction, if any) × non-Lambertian angular falloff of the opal viewed off-axis*. At 142 mm height and about 99 mm window half-diagonal, the corner view angle is about 35°. For **calibration accuracy**, only the product matters, because leafcal fits and divides it out. For **hardware acceptance across customer phones**, the box term must be isolated, because each phone's camera term differs.
- **Why spectral mismatch barely matters here.** Uniformity is a ratio of the same LED spectrum seen through the same diffuser, so the ~17 % absolute V(λ) error cancels to first order. It would reappear only if the spectrum varied across the window (see Q3). This is why the relative accuracy estimate above is far better than the absolute one.
- **JPEG.** leafcal's inverse-sRGB step is only an approximation. Burggraaff's 7–21 % RMS gamma errors apply across the full tonal range, but uniformity is measured over a narrow range (0.5–1.0 of white), where the error is smaller. Either way, the response curve should be measured once per phone: shoot the empty box at 5–7 shutter speeds in 1-stop steps with ISO and WB locked, and plot code value against exposure time in the window centre. This gives a per-phone linearization LUT for the range actually used, and costs nothing.

#### Recommended phone-only protocol (do now)
1. **Settings:** lock ISO, shutter, white balance and focus (manual focus at the diffuser) in the LeafDoc app. Use DNG if the phone allows it. Expose so the brightest window pixel is about 70–80 % of full scale in the green raw channel or at JPEG code ≤ 235, so nothing clips. Light only while shut: open and close the box, then wait for the warm-up time from Q4.
2. **Linearity check** (once per phone): the bracket series described above. Accept the phone for JPEG uniformity work if the fitted curve deviates from the inverse-sRGB model by < 3 % over 0.3–1.0 of white. Otherwise use DNG or the measured LUT.
3. **System map M_sys:** 5 shots of the empty box. Average them in linear space, median-filter, and compute the Q1 metric set. This is the operationally relevant number for leafcal.
4. **Camera term C**, using one of these methods in order of preference:
   - (a) **DNG GainMap route:** for DNG-capable phones, read the OpcodeList2 GainMap. It is the phone maker's own lens-shading estimate and roughly the inverse of C. Divide raw by it, then treat any residual as unknown at about ±3–6 % (iPhone internal-versus-sphere disagreement was 5.9 % RMS). Weak on its own, but free.
   - (b) **Defocused-diffuser flat:** put a scrap of the same opal acrylic, or 2–3 sheets of plain printer paper, directly against the phone lens. Hold it over the centre of the lit window so the lens sees a fully defocused, nearly isotropic source. Take 8 shots, rotating the phone 45° between them, and dither its position by a few mm. Average them in linear space. This is Burggraaff's "sun/monitor + paper diffuser" method, so expect about 4–5 % RMS accuracy, mostly from optical-centre error. Rotation averaging reduces that error.
   - (c) **Shift method with the cross-slot shuttle** (no extra parts): the clamp moves x ±35 mm and y ±5 mm. Take images at, for example, x = −30, −15, 0, +15, +30 mm. A box feature moves in the image while the camera term stays fixed, so the two factors can be separated by Kuhn-Lin-Loranz style least squares, or more simply by fitting `log M_k(u) = log B(u + s_k) + log C(u)` with low-order polynomials for both. The shift is only along one axis, so C is well constrained along x and only weakly along y. It also slightly changes view angles, which is acceptable for low-order terms.
   - (d) **180° box rotation (gold-standard DIY):** take the phone out of the clamp and fix it on a cheap stand at the same height, with the lid open or removed. Shoot the box, rotate the box 180° on the table, and shoot again, keeping it centred under the lens. Then M1 = B(u)·C(u) and M2 = B(−u)·C(u). M1/M2 gives the antisymmetric part of B directly, independent of C. A top-to-bottom slope is exactly this antisymmetric part, so this cleanly answers whether the 98 → 80 % slope is in the box or in the camera. Symmetric components (for example a centre-bright dome) cannot be separated by rotation and need (b) or (c).
5. **Box map B = M_sys / C.** Report the Q1 metrics for both M_sys and B.
6. **Accuracy statement to attach to results:** about ±1 % (precision, from shot-to-shot repeatability in Q4) and about ±3–5 % (accuracy of the camera-term removal). A box difference of < 5 % between two methods should not be read as real.
- **Exposure bracketing for the dim zone:** the bottom zone at 45–60 % is about 1 stop below peak. A ±1 EV bracket keeps it above about 30 % of full scale in at least one frame, where JPEG quantization is smaller. Merge in linear space. This is optional for the ship test.

### Gaps
- I found no published smartphone-RAW relative-uniformity accuracy for a backlit source. The ±2–5 % figures are my extrapolation from Burggraaff's flat-field residuals and DIY-method errors.
- Whether the CMF Phone 1's ISP applies adaptive (scene- or AWB-dependent) lens-shading correction in JPEG mode is unknown. The DNG GainMap's per-shot variation would reveal it: compare GainMaps from two shots.
- I found no measured angular luminance (goniometric) data for 2 mm opal PMMA. The view-angle falloff to 35° is therefore unquantified. Opal glass is described as near-Lambertian, but this is not shown for acrylic. — [VIAVI diffuser white paper](https://www.viavisolutions.com/en-us/literature/transmission-engineered-diffusers-white-papers-books-en.pdf), [Smith, Jonsson & Franklin 2003 on opal PMMA sheets](https://opus.lib.uts.edu.au/bitstream/10453/467/1/2003000482.pdf) (numbers not extracted)

---

## Q3. Reporting chromatic uniformity from phone images

### Takeaway
Report **channel-ratio maps** (R/G and B/G, each normalised to the window centre) from linear data with locked WB. Optionally convert to approximate **Δu'v'** with the camera's colour matrix. The measured 4 % B/G drift corresponds to roughly **Δu'v' ≈ 0.003**. That is below 1 JNCD (0.004) and visually negligible, but it is a ~4 % per-channel bias in transmittance unless leafcal fits each channel separately, which it does.

### Cited Findings
- VESA 9-point colour nonuniformity is the largest colour difference between any two of the 9 points. — [USPTO 8208018](https://image-ppubs.uspto.gov/dirsearch-public/print/downloadPdf/8208018)
- **1 JNCD = Δu'v' = 0.004** (CIE 1976 UCS), and DisplayMate takes **3 JNCD (≈ 0.012)** as the threshold of a visually noticeable display colour difference. — [DisplayMate: Reference sRGB colors](https://www.displaymate.com/Colors_30.html)
- Calibrated phone RAW reached about 2 % accuracy in band ratios, against about 10 % in absolute bands. Ratios are the robust quantity. — [Frontiers in Remote Sensing 2022](https://www.frontiersin.org/journals/remote-sensing/articles/10.3389/frsen.2022.940096/pdf)
- Phone lens shading is colour-dependent: there are separate per-CFA-channel gain maps, and "colour shading" is corrected along with vignetting. So the camera itself contributes ratio drift across the field. — [pixls.us discussion](https://discuss.pixls.us/t/smartphone-dngs-and-lens-shading/24858), [Android LensShadingMap](https://developer.android.com/reference/android/hardware/camera2/params/LensShadingMap)

### Inferences
- **My calculation**, using sRGB/Rec.709 primaries as a stand-in for the camera-to-XYZ matrix: a +4 % change in linear B with R and G fixed gives **Δu'v' ≈ 0.0026**. +2 % B gives 0.0013, +2 % G gives 0.0014, +2 % R gives 0.0010. As a rule of thumb, **1 % channel-ratio change ≈ Δu'v' 0.0005–0.0007** near white. The real phone matrix will change this by tens of percent.
- **Suggested chromatic metrics and thresholds** (my proposal):
  1. Max |R/G − 1| and |B/G − 1| over the usable window, each normalised to the centre. Ship gate ≤ 5 %, target ≤ 2 %.
  2. Approximate max Δu'v' against the centre. Target < 0.004 (1 JNCD).
  3. Ratio P5/P95.
- **Ratios measure the combined effect.** Ratio maps from a phone include the camera's colour shading. Use the same separation trick as Q2: the 180° rotation isolates the box's antisymmetric ratio drift. A plausible box cause of B/G drift is path-length or angle-dependent scattering in opal PMMA, with more blue scattered at oblique paths near the edges. This is untested and needs a source or measurement. A second cause is LED bin mismatch between strips, which would show as stripe-aligned ratio bands. The strips run along y, so a bin difference would appear as x-position bands.
- **The white-balance jump between two shots a minute apart** is almost certainly auto-WB or an adaptive ISP shading change, not the box. A 4000 K COB LED does not shift colour visibly in a minute. Verify by repeating with WB locked. If the jump persists with WB locked, look at the 9 V supply and boost converter. This is an inference.

### Gaps
- I did not find a published Δu'v' uniformity pass limit from VESA/IDMS for backlights (likely in IDMS §8 but not extracted). Values of 0.004–0.005 appear in industry and patent literature without a standard citation.

---

## Q4. Repeatability and stability: warm-up, shot-to-shot noise, day-to-day drift, across phones

### Takeaway
Borrow the LM-79-style stabilisation rule (consecutive readings 1 min apart within 0.5 %) only to **characterise** the box. LeafStudio is on for about 20 s per capture, so what matters is the **first-20-s output curve**. Measure four numbers with locked phone settings: the warm-up curve, shot-to-shot CV, day-to-day drift, and the spread between phones of the uniformity metrics.

### Cited Findings
- IES LM-79 specifies about a **30-minute stabilisation** for SSL products. — [Vektrex / Photonics.com](https://www.photonics.com/Article.aspx?AID=57372)
- California JA10.5, citing LM-79 for LEDs: stable when consecutive readings **1 min apart are within 0.5 %**. This is a secondary summary of the standard. — [Energy Code Ace JA10.5](https://energycodeace.com/content/ja105-test-procedure-lamp-stabilization-lamp-stabilization-s)
- Phone DIY flat-field replicates varied by about 3 % RMS. More than 50 frames are needed to separate bias variation from read noise. — [ar5iv 1906.04155](https://ar5iv.arxiv.org/html/1906.04155)
- Phone cameras show systematic differences of up to 40 % in absolute radiometric intercomparisons. — [Frontiers 2022](https://www.frontiersin.org/journals/remote-sensing/articles/10.3389/frsen.2022.940096/pdf)

### Inferences (proposed procedures; numbers are suggested acceptance values, not sourced)
1. **Warm-up / in-capture drift (do now):** from cold (box closed ≥ 10 min), close the box and shoot every 2 s for 60 s, then every 30 s up to 10 min, with locked ISO/shutter/WB. Plot the mean of a central 20 × 20 mm ROI. Report the drift between t = 2 s and t = 20 s, and the time to < 0.5 % per minute. If the 0–20 s drift is > 1 %, the app should wait a fixed time after closing, or leafcal must rely on the in-frame diffuser normalisation (it already does, because each frame is self-normalised). The **blank-frame option** is the one that is exposed: a blank shot at t = 5 s and a leaf shot at t = 60 s differ by the warm-up drift. Also run the test on a fresh battery and on a part-used one. A boost converter holds 12 V until dropout, but at the edge of dropout output can sag in minutes.
2. **Shot-to-shot:** 10 consecutive shots at steady state. Report the CV of the ROI mean (target < 0.5 %) and the per-pixel standard deviation of the normalised maps M_k/mean(M). Target < 1 % after 2 mm smoothing; this is the noise floor of any uniformity claim.
3. **Spatial stability:** divide shot 10 by shot 1. Any structure larger than the noise means something is moving, such as the diffuser seating or a flickering strip joint. The repaired strip should be checked this way.
4. **Day-to-day:** repeat the system map on 3 different days, with the phone reseated in the clamp each time. Track 9-region min/max and the P5/P95 change. Target ≤ 1 percentage point. Reseating tests clamp repeatability, which shifts the camera term relative to the box.
5. **Across phones:** take the system map with ≥ 3 phones (CMF Phone 1 plus any two others). The box map B from the Q2 separation should agree within ±3 % between phones. The system maps M_sys will not, because each phone's camera term differs. This is the strongest evidence that the box term has truly been separated.
6. **Flicker / PWM:** if the boost converter or a dimmer uses PWM, short shutters show banding. Test by imaging at 1/1000 s and 1/30 s. Banding at 1/1000 s means captures must use shutters that are a multiple of the PWM period.

### Gaps
- I found no data on COB LED strip output drift in the first seconds and minutes at this drive level. Junction-heating droop is typically a few percent, but I have no source specific to this part, so it must be measured.
- I could not find the LM-79 text itself to confirm the exact stabilisation wording.

---

## Q5. Design causes and fixes (recommendations for the hardware team, with expected gains)

### Takeaway
With 12.5 mm strip pitch at 23 mm height (spacing-to-height ratio S/H ≈ 0.54), **strip ripple is not the problem**. The geometry has large margin, since literature design values allow S/H ≈ 1.5–3.5. The measured faults are **edge effects and source imbalance**:
- The **sharp bottom-15 % falloff to 45–60 %** matches the textbook result that a uniform source plane gives **50 % irradiance exactly at its own edge**. The window extends to (or past) the end of the LED array without a good mirror.
- The **gradual slope** and the **weak-strip band** point to the Reflective Panel or end geometry, wall reflectance, supply imbalance or camera/view-angle terms. The 180° test in Q2 will show which.

The fixes, in order of value per effort: specular or high-reflectance end and side walls, extending the source beyond the window, white-coating the PLA cavity, matching strip drive, and masking what remains.

### Cited Findings
- **Spacing-to-height for direct-lit backlights:** a thin direct-lit backlight patent gives S/D ≈ 2 or more (typical 2–3, bounds about 1.5–3.5) for adequate uniformity with a plain front diffuser. — [US7220036B2](https://patents.google.com/patent/US7220036)
- Single-LED design study: illuminance uniformity of 0.92 at distance/height 3.33 and 0.91 at 5 (with secondary optics). — [Applied Optics 52(28) 7022](https://opg.optica.org/abstract.cfm?URI=ao-52-28-7022)
- The **Moreno et al. 2006 (Applied Optics)** Sparrow-criterion approach chooses LED spacing so that the minimum between neighbouring irradiance peaks vanishes. Later work notes that it only guarantees the central point, not the whole target, especially at array edges. — [Moreno et al. via Scribd copy](https://www.scribd.com/document/558768621/Op-Teng-2007), [Zhang et al., SPIE 7655](https://spiedigitallibrary.org/conference-proceedings-of-spie/7655/76551X/Optimization-for-LED-arrays-to-achieve-uniform-near-field-illumination/10.1117/12.865937.full)
- **Edge-weighted LED spacing** (denser LEDs near the edges) is patented specifically to extend the uniform range. — [USPTO 9388967](https://image-ppubs.uspto.gov/dirsearch-public/print/downloadPdf/9388967)
- **Hollow backlight cavities:** recycling and uniformity depend on the reflectance and specularity of the front, back **and edge** reflectors. Side reflectors are sealed to the front and back reflectors to minimise loss. A deeper cavity improved uniformity in one example (10 → 13.5 mm for about 87 %). Uniformity gets harder as the source area shrinks relative to the output face. These are patent claims. — [USPTO 8523419](https://image-ppubs.uspto.gov/dirsearch-public/print/downloadPdf/8523419), [US8848132B2](https://patents.google.com/patent/US8848132B2/enExample), [WO2008144656A2](https://patents.google.com/patent/WO2008144656A2/show.php)
- A partially transmissive, recycling front reflector can give uniformity and colour mixing without a strong diffuser. — [USPTO 8591052](https://image-ppubs.uspto.gov/dirsearch-public/print/downloadPdf/8591052)
- **PLA cavity lining:** printed PLA/ABS have "inherently low reflectance and poor surface uniformity". A drop-cast **BaSO4 + acrylic binder** coating on PLA gave stable, broadband, highly diffuse reflectance. TiO2 had the highest reflectance from 550–800 nm but cracked or detached, while only BaSO4 stayed intact. Standard white paints gave **significantly lower and inconsistent** reflectance. (IMEKO 2025/2026, recent.) — [Acta IMEKO: Characterization of high-reflectance diffuse coatings for 3D-printed optics](https://acta.imeko.org/index.php/acta-imeko/article/view/2253), [Unimore 2025 Photomet reflectance coating](https://iris.unimore.it/bitstream/11380/1395279/1/2025_Photomet_ReflectanceCoating.pdf)
- **White PLA transmits light,** so an inside paint layer was needed in a 3D-printed integrating sphere. TiO2-painted printed surfaces performed similarly to specialist BaSO4 coatings in that study. — [Otago: optical performance of a 3D-printed integrating sphere](https://ourarchive.otago.ac.nz/esploro/outputs/journalArticle/The-optical-performance-of-a-3D/9926748105701891)
- BaSO4 coatings are moisture-sensitive and age under UV (older patent statement). — [USPTO 7754339](https://image-ppubs.uspto.gov/dirsearch-public/print/downloadPdf/7754339)
- Opal glass is a volume diffuser with near-Lambertian output but low efficiency (about 23 % transmission for a 60° FWHM type), and its transmission can vary between production batches. — [VIAVI](https://www.viavisolutions.com/en-us/literature/transmission-engineered-diffusers-white-papers-books-en.pdf), [Edmund Optics opal glass](https://www.edmundoptics.com/optics/windows-diffusers/optical-diffusers/Opal-Diffusing-Glass/)

### Inferences (my own calculations; ideal Lambertian source plane, no diffuser blur, black walls unless stated)
- **Ripple check.** S/H = 12.5/23 ≈ 0.54, about 3–6× below the patent's 1.5–3.5 range. Inter-strip ripple at the diffuser should be invisible. Implication: the hardware team could move the diffuser closer to the LEDs (for example to about 15 mm, S/H ≈ 0.8) without ripple, which shortens the edge-falloff zone (see next point). Alternatively, the strips could be thinned out.
- **Edge falloff from a finite source plane.** The irradiance at height h above a uniform Lambertian half-plane, at horizontal distance d inside its edge, is E/E∞ = ½(1 + d/√(d² + h²)). This is the configuration factor of a differential element to a parallel half-plane. With h = 23 mm:

  | d inside source edge (mm) | 0 | 5 | 11.5 | 23 | 46 | 69 |
  |---|---|---|---|---|---|---|
  | E/E∞ | 0.50 | 0.61 | 0.72 | 0.85 | 0.95 | 0.97 |

  The observed **45–60 % over the bottom ~15 % (~20 mm)** matches the window edge sitting at or slightly beyond the source edge, with weakly reflecting walls. Candidate locations:
  - The **handle end**, where the angled Reflective Panel sits under the diffuser frame and the strips start under its foot. Part of the LED area there may be shadowed by the panel, which effectively moves the source edge inward.
  - The **x edges**, where the outer strips at ±62.5 mm sit only about 5 mm inside the 67.5 mm half-width window edge (if the 135 mm dimension is x). The model gives about 0.39–0.5 at the window edge.

  First confirm which physical end is "bottom" in the image. Placing a small opaque marker on one known corner of the diffuser is enough.
- **Fix A: specular mirror walls at the source edge** (highest value). An ideal mirror at the source edge creates an image source, so the half-plane looks infinite: E/E∞ = ½(1 + a) + R·½(1 − a), with a = d/√(d² + h²). With R ≈ 0.95 (aluminised Mylar, mirror tape, or polished aluminium tape) the window edge goes from **0.50 to about 0.97**. The mirror must run from the LED plate up to the diffuser, and the source must reach all the way to the mirror, so strips or the LED plate must butt against it. Cost: a few dollars of mirror film. With R = 0.85 (cheap aluminium tape) the edge is about 0.92.
- **Fix B: diffuse high-reflectance walls** (white BaSO4/TiO2 paint, or PTFE sheet / plumber's PTFE tape). These help less than a mirror at the very edge, because a diffuse wall re-emits light in all directions rather than imaging the source. They also raise cavity recycling overall, which flattens the slope. Expected gain: perhaps half to two-thirds of Fix A's edge improvement. This is my estimate, not sourced; verify with the phone test. Bare printed PLA is the worst option, because it is low-reflectance and translucent (light leaks into the walls).
- **Fix C: extend the source beyond the window.** For ≥ 0.95 at the window edge without mirrors, the source must extend about 2h ≈ 46 mm past the window edge. That is impossible in this enclosure at h = 23 mm. At h = 12 mm, ≥ 0.95 needs about 24 mm past the edge, and about 12 mm gives 0.85. Combine a lower diffuser height with Fix A, or add **edge-weighted** extra strips or segments at the falloff end. The 50 mm cut pitch of the COB strip limits options. A strip laid crosswise along the bottom edge is the simplest version, run at ~1.5× the interior drive or doubled.
- **Fix D: weak strip / dark band.** At S/H 0.54 the strip directly beneath a point contributes about a = (p/2)/√((p/2)² + h²) ≈ 26 % of the irradiance there (configuration factor of a 12.5 mm-wide band). So a strip at 50 % output gives about a **13 % dip**, and a dead strip about **26 %**, spread over a band roughly ±h wide. Fixes: replace or re-solder the strip, and check every joint. Feed both ends of the strip bus, or use star wiring, so cumulative voltage drop across the daisy-chained bridges doesn't dim the far strips. Make sure the two boost boards are trimmed to the same output voltage, or a left/right step appears along the split. Strips from the same reel avoid bin mismatch, which also helps the B/G drift.
- **Fix E: slope 98 → 80 %.** First establish that it is in the box (180° rotation, Q2 4(d)). If it is in the box, the likely contributors are: (i) the Reflective Panel at one end, which adds or removes light; (ii) asymmetric wall reflectance, for example a dark part or a gap at one end; (iii) supply imbalance along the chain; (iv) partial shadowing. Tilt of the diffuser **does not** matter in the interior, because an infinite uniform plane gives irradiance independent of height. Tilt only changes the edge zones. Expected gain if fixed by Fix A/B plus a balanced supply: slope reduced to ≤ 5–10 % (estimate).
- **Fix F: double-diffuser stack.** A second opal sheet, or a 1–2 mm air gap plus a thin diffusion film, smooths local structure (strip bands, the weak-strip dip). It does **not** fix edge falloff or large-scale slopes, since it only blurs at mm scale. It also costs roughly half the light per opal layer (opal is inefficient). Recommend it only if Fix D can't be done.
- **Fix G: mask the unusable zone** (do now, zero risk). Print a black frame or matte tape mask that covers the bottom ~15–20 mm (or whatever Q6 says), and have the app/leafcal ignore it. This trades about 12–15 % of the window area for a large cut in fit residual. Tell the user "place the leaf inside the marked area". Note that the diffuser-fit region then also shrinks; keep the "< 8 % bare diffuser" QC in mind.
- **Do-now versus later:** for the 2026-12-18 ship, Fix G (mask) plus a Fix A mirror-film strip on the falloff wall are 30-minute jobs that need no reprinting. Checking the strip joints and supply (Fix D) is also quick. Fixes B, C and F (reprint, repaint, lower diffuser) are for the next revision.

### Gaps
- I found no measured data on how diffuse versus specular side walls change edge falloff in a cavity this shallow. Fix B's expected gain is an estimate.
- I found no measured reflectance numbers for white PLA, the hemispherical reflectance of white paint on PLA, or PTFE tape in this context (PTFE sheet is commonly quoted at ≥ 95 %, but I did not source a figure here).
- I could not get the Moreno 2006 closed-form spacing value for line sources or for an imperfect Lambertian m.
- The opal sheet's own lateral scattering length (how much it blurs the 50 % edge) is unknown and would soften the table above somewhat.

---

## Q6. How much nonuniformity the software flat field can tolerate, and a "usable window" criterion

### Takeaway
Shot noise and quantisation in dim zones are **not** the limiting cost. At 45–60 % illumination, relative noise grows only about 1.3–1.5×, and JPEG code steps grow from about 3 % to 4 % of a dark-leaf signal. The real cost is **systematic**:
- **Model misfit:** a degree-1/2/4 polynomial cannot follow a 50 % edge over ~20 mm. The residual leaks straight into leaf transmittance and into the < 0.85 segmentation.
- **Gradient × misregistration:** relevant for the blank-frame option and for leaf-induced glow.

Define the usable window as where the illumination is ≥ 0.70 of the peak, the local gradient is ≤ 1 %/mm, and the chosen fit leaves ≤ 2 % residual. Mask the rest.

### Cited Findings
- Edge pixels in a vignetted field have lower SNR, scaling as g^-1/2 where g is the flat-field gain. Burggraaff et al. recommend placing objects of interest near the optical centre. — [ar5iv 1906.04155](https://ar5iv.arxiv.org/html/1906.04155)
- A smooth radial model leaves about 1.4–3 % RMS residual even for camera vignetting, which is a smooth, well-behaved function. Pixel maps are recommended only when sub-percent precision is needed. — [ar5iv 1906.04155](https://ar5iv.arxiv.org/html/1906.04155)
- Imatest crops "just inside the bright area" and allows "steep falloff near the edges" to be omitted. This is precedent for excluding an edge zone from both the metric and the use area. — [Imatest KB](https://imatest.atlassian.net/wiki/spaces/KB/pages/11415453872/Lightbox+Uniformity+Comparison)

### Inferences (my analysis)
- **Noise amplification.**
  - *Shot noise:* the transmittance T = S/F has relative noise ≈ σ_S/S, because F is fitted over thousands of pixels and is nearly noiseless. At 50 % illumination the photon count halves, so the relative noise is √2 ≈ 1.4× that in the brightest area.
  - *JPEG quantisation*, checked with the sRGB curve: for a dark leaf (T = 0.05), one code step is about 3.1 % of the signal under full illumination and about 4 % at 50 % illumination. Quantisation σ = step/√12 ≈ 0.9 % versus 1.2 %.

  Both are minor and average down over a leaf. Noise is therefore **not** what sets the usable window, unless illumination falls below about 0.3 of the peak (or the exposure is set very low to avoid clipping elsewhere).
- **Fit residual is what sets it.** With the current profile (≈ 0.98 → 0.80 slope, then 0.45–0.6 in the bottom 15 %), the degree-2 fit will compromise. It overshoots near the bottom edge and undershoots just inside it. Residuals of 5–15 % near that zone are plausible, which would trigger the existing WARN (> 3 %) or FAIL (> 8 %) QC. Under a leaf, the error is extrapolation rather than interpolation, which is worse. Masking the bottom zone should drop the fit RMS to about the level of the smooth slope, probably below 2 % with degree 2. This needs verifying on the actual images.
- **Gradient × registration.** The bottom zone falls about 40–50 % over about 20 mm, roughly **2 %/mm**. If the blank frame and the leaf frame differ by 0.5 mm in registration (phone reseated, clamp play, diffuser shift), the flat field is wrong by about 1 % there. Over the core slope (18 % over 145 mm ≈ 0.12 %/mm) the same shift costs about 0.06 %. Leaf adjacency glow and lateral light spread under the leaf also bias F most where the gradient is steep. This is why ≤ 1 %/mm is a sensible criterion.
- **Segmentation threshold.** A 0.85 threshold on T means a flat-field error of e shifts the effective threshold by about e. A 5 % misfit near the edge turns bare diffuser into "leaf" (or the reverse) wherever true T is within 5 % of 0.85, which biases area. In an unmasked bottom zone with a large negative residual, bare diffuser could read below 0.85 and be counted as leaf.
- **Proposed usable-window criterion** (computed once per box with the system map, stored as a mask):
  1. Relative illumination ≥ 0.70 of the window's 95th percentile.
  2. Local gradient ≤ 1 %/mm, measured over 5 mm.
  3. Residual of the chosen polynomial fit to the empty-box map ≤ 2 % absolute everywhere, and ≤ 1 % RMS.
  4. Inset ≥ 5 mm from the diffuser frame, to avoid the frame shadow and edge glints.

  Report the usable area as a percentage of the 135 × 145 mm window. Target ≥ 80 % now and ≥ 90 % after the hardware fixes. The app's guide or crop overlay should show this area to the user.
- **Prefer the blank frame where available.** A blank (empty-box) frame flat captures sharp features that no polynomial can, including the edge falloff and a weak-strip band. Its own costs are the registration and warm-up errors above, plus double the noise contribution if it is not averaged; averaging 4–8 blank frames fixes that. A hybrid is the robust choice for shipping: use the blank frame for shape, and rescale it per capture by a low-order (degree 0–1) fit to the visible bare diffuser to remove exposure and LED drift.

### Gaps
- I found no published tolerance analysis for fitted-surface flat fields under strong edge gradients. The residual magnitudes above are estimates and should be checked by running leafcal's fit on the existing empty-box images with and without the bottom mask.
- I found no literature quantifying when "a dim region becomes unusable" for transmittance imaging. The 0.70 / 1 %/mm / 2 % thresholds are engineering proposals.
