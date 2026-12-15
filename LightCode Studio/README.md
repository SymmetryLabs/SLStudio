# LightcodeOSCStudio

## Open Stage Control project

`lightcode-studio.config` is a saved Open Stage Control 1.31.1 launcher configuration that loads only the pattern browser interface. It combines:

- Session: `pattern-browser/example-session.json` (one full-window frame widget)
- Custom module: `pattern-browser/custom-module.js`

To use it, open the Open Stage Control launcher, choose **Load** from the menu, select `lightcode-studio.config`, then press **Start**.

Note: Open Stage Control launcher configurations use absolute paths. This file currently points at the checkout in `/Users/Cameron/Desktop/ProgrammingStuff/SLStudio2/SLStudio`; if the folder is moved, update the two paths in `lightcode-studio.config`.
