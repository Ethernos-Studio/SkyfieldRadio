# HF / VHF antenna NEC-2 results

> **Current data for Skyfield 0.4.52 / Groundwave 0.3.1:** every antenna in the catalog now uses NEC-2 SWR tables and full 3D gain patterns. See [Current all-antenna NEC-2 data](#current-all-antenna-nec-2-data-0452--groundwave-031) below. The earlier "7 MHz first batch" sections are kept as history; several geometries, wire gauges and heights were corrected in 0.4.52, so use the current tables for gameplay.

## Current all-antenna NEC-2 data (0.4.52 / Groundwave 0.3.1)

Engine: `nec2-wasm` 0.2.0 (NEC-2), with official LLNL NEC-2D cross-checks for the new GP, FD and Yagi designs. Ground for ground-mounted antennas: `GE 1`, `GN 2 0 0 0 13.000 0.005000 0 0` (average ground). Yagis and the handheld rubber duck are free-space. Every SWR/gain number below is from a NEC run, not from an R/Q or Gaussian approximation.

Raw simulation outputs and scripts:
- `nec-harness/yagi_design/yagi_final.json`, `yagi_official_check.json`
- `nec-harness/legacy_vhf/legacy_final.json`, `legacy_official_check.json`
- `nec-harness/gp070/gp070_final.json`
- `nec-harness/fd_design/fd_final.json`
- `nec-harness/hf_design/hf_final.json`
- Pattern pack: `groundwave/src/main/resources/dev/groundwave/antenna/nec_patterns.bin.gz` (25 patterns, 5° azimuth × 5° elevation, −90°..+90° elevation; 0.1 dBi quantisation). Pattern IDs are listed in the pack manifest `nec-harness/nec_patterns_input.json`.

All 3D patterns use the game convention +X east, +Y up, −Z north; azimuth 0° = north, 90° = east. Ground-mounted patterns are −120 dBi below the horizon.

### Legacy VHF/UHF antennas (now NEC-2)

| Antenna | Model | 145.5 MHz Z | SWR at 145.5 MHz | Max gain | Peak elevation | Notes |
|---|---|---|---|---|---|---|
| A-GP-144 | 0.5152 m vertical, 4×0.5625 m radials 45° down; feed 1.256 m | 62.26 + j36.82 Ω | 1.98 | 3.19 dBi (grid), 3.40 dBi fine | 10° (fine 12°) | 144–148 MHz SWR 1.89–2.12; 25 mm element / 12.5 mm radials; official NEC-2D identical |
| A-GP-185 | 1.2879 m (5/8λ) vertical, 5×0.6375 m radials 45° down; feed 2.038 m; Q100 base coil 93.65 nH | 59.29 − j0.01 Ω | 1.19 | 6.29 dBi | 40° | Coil R≈2.67 Ω; efficiency 98.6%; 144–148 MHz SWR 1.19–1.42; official identical |
| A-I-0487 whip | 0.4862 m rod, 4×0.6 m counterpoise (vehicle/mount assumption), average ground | 29.96 + j1.03 Ω | 1.67 | 0.40 dBi | 25° | 144–148 MHz SWR 1.66–1.70 |
| A-B-0487 rubber duck | 0.4862 m rod, 0.25 m radio-body counterpoise with 10 Ω body loss, Q100 293.22 nH coil, free space | 78.43 − j0.00 Ω | 1.57 | −1.68 dBi | 0° | Efficiency 86.2%; 144–148 MHz SWR 1.56–1.79 |

The three dual-band Yagis were re-designed as cross-polarised shared-boom arrays: VHF elements horizontal, UHF elements vertical (the live model's z=90° rotation), all 11/8/11 elements and mutual coupling included, elements insulated from the boom (boom/mast not in the NEC model). The old element lengths were up to ~5 % (VHF) and ~13 % (UHF) long for the bands and UHF elements collided with VHF elements; element lengths and z positions were re-optimised. Existing model height, rotation and material edits were preserved.

| Antenna | VHF elements / UHF elements | 145.5 MHz Z / SWR | 435 MHz Z / SWR | Max gain VHF / UHF | Front-to-back VHF / UHF | HPBW az × el VHF / UHF |
|---|---|---|---|---|---|---|
| A-Y-U4V7-15 | 7 horizontal / 4 vertical | 32.9 + j2.8 Ω / 1.53 | 35.1 − j8.3 Ω / 1.50 | 9.35 / 9.98 dBi | 13.2 / 24.3 dB | 55.1×73.4° / 65.8×51.8° |
| A-Y-U5V3-15 | 3 horizontal / 5 vertical | 30.1 − j4.3 Ω / 1.68 | 43.3 − j15.4 Ω / 1.43 | 8.28 / 10.78 dBi | 16.6 / 11.9 dB | 62.9×98.6° / 54.3×46.1° |
| A-Y-U7V4-15 | 4 horizontal / 7 vertical | 37.2 − j5.4 Ω / 1.38 | 50.8 + j10.6 Ω / 1.23 | 9.51 / 11.90 dBi | 10.3 / 22.6 dB | 53.3×70.0° / 44.7×40.2° |

Band SWR ranges: U4V7 144–148 MHz 1.69–1.81, 430–440 MHz 1.48–1.82; U5V3 1.81–1.67 (min 1.67 at 146) / 1.79–1.09; U7V4 1.79–1.32 (min 1.32 at 146.5) / 1.13–1.82. Official NEC-2D at 145.5/435 MHz matches the wasm values to 0.01 Ω. Element tables (lengths/positions) are in `yagi_final.json` and in the three `a_y_*_15.json` models.

### Direct-ground HF antennas

| Antenna | Geometry | Center R/X | SWR | Gain / efficiency | Notes |
|---|---|---|---|---|---|
| A-DP-070 | 20.2 m dipole at 10 m, 12 mm wire, average ground | 7.05: 78.2 − j2.9 Ω | 7.0–7.3: 1.59 / 1.57 / 1.62 / 1.73 / 1.88 / 2.07 / 2.29 | 6.02 dBi @70° | Old 3 mm value was 76.19 − j13.83; 12 mm gauge raises R and flattens X. |
| A-IV-070 | current visual: wire apex 5.96 m, arms 10.1 m at 36° below horizon, ends ≈0.02 m, 12 mm wire | 7.05: 73.97 + j68.95 Ω | 7.0–7.3: 2.75 / 3.12 / 3.52 / 3.95 / 4.41 / 4.90 / 5.41 | 0.60 dBi @90° | The old 1.13/2.25 dBi data used an idealised 6.5 m apex/0.56 m ends, which is not the live model. Needs AT-100; current visual is ~0.54 m lower than the old ideal. |
| A-GP-070 | 2 m feed, 10.4 m vertical (12.4 m top), 4×10.5 m radials drooping 9.5°, tip 0.27 m, 36/24/17 mm rods | 7.05: 47.70 + j1.36 Ω | 7.0–7.3: 1.10 / 1.06 / 1.14 / 1.25 / 1.37 / 1.51 / 1.65 | −0.40 dBi @25° (fine −0.36), HPBW 35° | Previous 2.83 m/45° radials gave SWR 13.9 (electrically far too short). Official NEC-2D at 7.05: 47.89 + j1.43 Ω, SWR 1.05. |
| A-LV-070 | current visual: 2.07 m radiator + top hat at 2.36 m, 4×2.475 m radials at 0.29 m, Q200 base coil 17.33 µH | 7.05: 9.16 + j0.0 Ω | 7.0–7.3: 5.79 / 5.46 / 5.75 / 6.65 / 8.14 / 10.17 / 12.74 | −6.63 dBi @30°, efficiency 58.1% | Includes the visual top hat (old NEC had none and used 28.21 µH). Rcoil 3.84 Ω. Needs AT-100. |
| A-EF-100 | 20.2 m wire at 6 m + 2 m perpendicular counterpoise, 12 mm wire, 6 m mast, ideal 49:1 unun | 7.05: 2473.5 − j804.3 Ω raw; 50.48 − j16.41 Ω after 49:1 | 7.05: 1.38; 14.1: 2.74; 21.1: 6.03; 28.5: 6.80 | 7.05: 5.61 dBi @90°; 14.1: 6.35 @45°; 21.1: 7.89 @30°; 28.5: 9.62 @20° | 80 m 241–416, 30 m 63, 17 m 37.7, 12 m 27–28: outside 10:1 AT-100 matching. Pattern grid includes 3.8/7.05/10.1/14.1/18.1/21.1/24.9/28.5 MHz. The 6 m mast/counterpoise orientation were made consistent with this electrical model. |

The EFHW was re-simulated with the actual visible 12 mm wire and 2 m counterpoise at right angles to the wire (north). The old wasm run used 3 mm wire and a counterpoise in a different orientation; the current 7.05 MHz value is 1.38 after 49:1, matching the old official NEC-2D value of 1.38.

### A-FD-3B common-feed fan dipole

All three dipoles are connected to the same two feed terminals (L/R nodes across a compact 0.04 m balun gap, with short internal leads to the rendered arm roots). The earlier "fanbus" experiment shorted the left and right halves at a single central node and was invalid. Geometry: 40 m 20.475 m total horizontal; 20 m 10.59 m total at +35°; 10 m 5.58 m total at +15°; 12 mm wire, feed 10 m, average ground. 40/20/10 m element lengths and the 20/10 m fan angles were optimised with the mutual coupling present.

| Band | Center R/X | SWR at center | Max gain | Peak elevation | Band SWR range |
|---|---|---|---|---|---|
| 40 m | 7.05 MHz: 55.51 + j9.36 Ω | 1.23 | 7.51 dBi | 70° | 7.0–7.3: 1.10–2.06 |
| 20 m | 14.2 MHz: 26.36 + j10.22 Ω | 2.00 | 8.04 dBi | 25° | 14.0–14.35: 2.27–2.00–2.10 |
| 10 m | 28.5 MHz: 31.38 + j9.21 Ω | 1.68 | 11.54 dBi | 15° | 28.0–29.7: 4.13–1.68–2.62–4.33 |

The 10 m band is narrow because the three bands load each other in a true common-feed fan; 28.0/29.7 MHz are outside the 2:1 range. Use AT-100 on 10 m edges. Official NEC-2D at 7.05: 55.60 + j11.82 Ω, SWR 1.28. The previous FD numbers came from individually tuned, decoupled elements and are not valid for the common-feed antenna.

### 3D patterns and runtime integration

`NecPatternLibrary` loads 25 full 3D grids. `YagiGeometry`, `GroundPlaneGeometry`, `WhipGeometry` and `HfAntennaGeometry` interpolate the grids bilinearly; SWR tables are linearly interpolated. Mounted antennas rotate the target into the mount yaw/pitch frame; Yagis use their FACING/rotator yaw. `AntennaKind` no longer contains any hand-written HF elevation curves or R/Q formulas. Handheld TX/RX now uses the A-B-0487 rubber-duck gain and SWR model; the A-I-0487 block whip uses its own model. Feed heights were corrected (whip 0.081 m, AGP-144 1.256 m, AGP-185 2.038 m, Yagi boom 1.953 m, IV 5.96 m, LV 0.29 m, EF 6 m, GP 2 m, DP/FD 10 m plus mount height).

Known modelling limits: Yagis are free-space thin-wire models (metal boom/mast and element mounts are not included); the AGP/Yagi thick-element meshes use NEC's thin-wire kernel; the FD and EF ununs/baluns are ideal (no core loss); patterns are at the stated nominal heights, not re-solved for every mount height; polarization is not tracked by the game's scalar gain path. These are limits of the present NEC model, not hand-written replacements.

## Historical: HF antenna NEC-2 results (7 MHz first batch)

Engine: `nec2-wasm` 0.2.0 (port of public-domain NEC-2 / nec2c), run locally in Node.
Ground: Average ground `GE 1`, `GN 2 0 0 0 13.000 0.005000 0 0` (epsr 13, sigma 0.005 S/m). Feed 50 ohm unless noted. Copper wires.

Raw JSON in this folder: `results.json` (IV/DP/GP original + FD first pass), `results2.json` (GP connected, LV Q80, fan common-feed experiment, EF 30.5m), `results3.json` (final: EFHW 20.2m 49:1, LV Q200, individually tuned fan-dipole elements).

## A-IV-070 inverted V
Model: two 10.099 m arms, apex 6.5 m, angle 36 deg below horizon, 3 mm copper, ends 0.56 m.
Sweep (z = 50 ohm SWR): 7.00 1.19 / 7.05 1.18 / 7.10 1.39 / 7.15 1.67 / 7.20 2.00.
At 7.05: Z = 57.46 + j4.43 ohm, max gain 2.02 dBi at 90 deg zenith; elevation gain: 15 deg -5.59, 30 -2.36, 45 0.14, 60 1.26, 75 1.87 dBi. HPBW 46 deg.

## A-DP-070 horizontal dipole
Model: 20.2 m total, centre height 10 m, 3 mm copper.
Sweep: 7.00 1.82 / 7.05 1.66 / 7.10 1.59 / 7.15 1.62 / 7.20 1.73.
At 7.05: Z = 76.48 - j17.19 ohm; max gain 6.02 dBi at 68 deg; elevation gain 15 deg -0.32, 30 3.80, 45 5.55, 60 5.98, 75 6.01 dBi. HPBW 62 deg.
(Resonant length at 7.05 m would be 20.47 m; 20.2 m kept to match the visual model data.)

## A-GP-070 full-size ground plane
Model: 10.5 m vertical, four 10.5 m radials at 0.2 m above average ground, 3 mm copper.
Sweep: 7.00 1.31 / 7.05 1.38 / 7.10 1.54 / 7.15 1.74 / 7.20 1.98.
At 7.05: Z = 39.26 + j9.64 ohm; max gain -0.45 dBi at 26 deg; elevation gain 15 -1.18, 30 -0.55, 45 -1.95, 60 -5.37, 75 -10.82 dBi. HPBW 42 deg.

## A-FD-3B fan dipole
Elements are tuned individually (first-order decoupled model; inter-element mutual coupling of a common-feed fan is not included):
40 m: length 20.47 m at 10.0 m -> SWR 1.60/1.59/1.68/1.86/2.09 at 7.00/7.05/7.10/7.15/7.20; Z@7.05 79.30+j0.28; gain 6.03 dBi@70 deg.
20 m: length 10.32 m at 10.3 m -> SWR 1.59/1.44/1.40/1.49/1.57 at 14.00/14.10/14.20/14.30/14.35; Z@14.2 69.91+j0.53; gain 7.30 dBi@28 deg.
10 m: length 5.11 m at 10.6 m -> SWR 1.64/1.42/1.76/2.42/2.75 at 28.0/28.5/29.0/29.5/29.7; Z@28.5 70.98+j1.17; gain 7.68 dBi@14 deg.

## A-EF-100 end-fed half-wave
Model: 20.2 m wire at 6 m, end-fed, 2 m counterpoise, 49:1 unun (SWR computed on Z/49), 3 mm copper.
Sweep (after 49:1): 3.5 499.85 / 7.00 1.18 / 7.05 1.29 / 10.1 60.88 / 14.1 2.61 / 18.1 36.02 / 21.1 6.01 / 24.9 25.49 / 28.5 6.95 / 29.7 1.51.
At 7.05: Z = 3162.96+j6.63 ohm, 64.55+j0.14 after 49:1; max gain 5.67 dBi@88 deg. At 14.1: 6.34 dBi@46 deg; 21.1: 7.84@30 deg; 28.5: 9.62@22 deg.

## A-LV-070 2.5 m inductively loaded vertical
Model: 2.5 m vertical, four 2.5 m radials at 0.2 m, base loading coil tuned to X=0 at 7.05 MHz: L = 28.21 uH, Q = 200 -> Rcoil = 6.25 ohm.
Sweep: 7.00 5.45 / 7.05 4.75 / 7.10 5.42 / 7.15 7.39 / 7.20 10.60. Z@7.05 = 10.53 + j0 ohm.
Efficiency 40.7%, max gain -8.56 dBi at 28 deg; elevation gain 15 -9.58, 30 -8.56, 45 -9.43, 60 -12.21, 75 -17.24 dBi. HPBW 46 deg.
This is why the 2.5 m loaded vertical needs the AT-100 (raw SWR 4.75 at resonance) and why its real gain is much lower than a full-size vertical.

## Official LLNL NEC-2D cross-check

Official source: `nec2dx.f` (double precision, LLNL public domain, copied from xnec2c/KJ7LNW mirror). Built locally with:
`gfortran -O0 -std=legacy -fallow-argument-mismatch -fallow-invalid-boz -o nec2dx_o0.exe nec2dx.f`.
Note: `-O2` triggered a compiler UB symptom (hang); `-O0` is required for this old source. Official NEC-2D also yields NaN on the 2nd+ point of a multi-frequency XQ sweep over finite ground, so each frequency was run in its own deck; those single-point sweeps are in `official_sweep.json`.

Comparison at 7.05 MHz (official NEC-2D vs nec2-wasm):
- IV: 54.46+j4.26 / SWR 1.13 / 2.25 dBi vs wasm 57.46+j4.43 / 1.18 / 2.02 dBi.
- DP: 76.19-j13.83 / SWR 1.61 / 6.05 dBi@70 vs wasm 76.48-j17.19 / 1.66 / 6.02 dBi@68.
- GP: 39.38+j9.69 / SWR 1.38 / -0.46 dBi@26 vs wasm 39.26+j9.64 / 1.38 / -0.45 dBi@26.
- LV (Q200, 28.21 uH): 10.53-j0.01 / SWR 4.75 / -8.56 dBi@30 vs wasm 10.53+j0.00 / 4.75 / -8.56 dBi@28.
- FD 7.05m element (20.47m): 76.95-j7.78 / SWR 1.57 vs wasm 79.30+j0.28 / 1.59.
- FD 14.2m element (10.32m): 69.91+j0.53 / SWR 1.40 vs wasm identical.
- FD 28.5m element (5.11m): 70.98+j1.17 / SWR 1.42 vs wasm identical.
- EFHW 20.2m: official 3349.95+j147.07 (SWR 1.38 after 49:1) at 7.05, 1015.06+j364.38 (2.66) at14.1, 416.4+j278.6 (6.07) at21.1, 363.91+j433.82 (6.95) at28.5; WASM was close except 7.05 high-Z point (3162.96+j6.63, 1.29). Game tables now use official values at checked points.

Official sweep results:
`iv`: 7.00 53.23-j6.76 (1.16); 7.05 54.46+j4.26 (1.13); 7.10 55.69+j15.29 (1.36); 7.15 56.97+j26.34 (1.66); 7.20 58.27+j37.41 (2.00).
`dp`: 7.00 74.21-j24.59 (1.75); 7.05 76.19-j13.83 (1.61); 7.10 78.21-j3.09 (1.57); 7.15 80.28+j7.64 (1.63); 7.20 82.39+j18.35 (1.77).
`gp`: 7.00 38.67+j2.73 (1.30); 7.05 39.38+j9.69 (1.38); 7.10 40.11+j16.66 (1.54); 7.15 40.87+j23.64 (1.74); 7.20 41.63+j30.62 (1.98).
