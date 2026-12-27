# HF antenna NEC-2 results (7 MHz first batch)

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
