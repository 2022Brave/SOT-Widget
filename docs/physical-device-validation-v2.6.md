# Physical device validation
Samsung Galaxy S24+ and OPPO Find X10: record app build, OS, launcher, display rate, brightness, charger and ambient conditions.
- Add and resize all widgets in each typography and glass/AMOLED/light style. Verify labels, timer, filters and touch actions.
- Drag both sliders, release, scroll-cancel, use keyboard/TalkBack, test RTL and disabled animations.
- Connect, charge, full, unplug; all styles; background/resume and rotate. Real sensor text must remain accurate.
- Compare 60 Hz and highest refresh setting; run each render mode for 60 seconds with diagnostics; collect CPU draw cadence, mean/max and over-budget count. CPU draws are not presented FPS.
- Compare 10-minute idle baseline and each mode at matched brightness, repeat after cool-down; log battery, thermal status and PSS. Do not deliberately overheat.
- Upgrade signed OTA, confirm preferences and widgets persist.
Physical results pending; CI is not device validation.
