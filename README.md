# Voxtavium - Fork of Celeritas

![Voxtavium logo](modern/src/main/resources/icon.png)

Voxtavium is a free and open-source performance & shaders mod for 1.12.2. It is a fork of Celeritas, which is a fork Embeddium (which itselfwas based on the last FOSS-licensed version of Sodium) and Oculus 1.7.

Legacy `celeritas` and `embeddium` identifiers remain in place for configuration, add-on, and upgrade compatibility.

## How to use
Voxtavium requires Thallium Relauncher and Java 21+. It will not run on Java 8. Other mods that launch the game onto Java 21+ will not work with Voxtavium.

### Client installation

1. Set up [Thallium Relauncher](https://codeberg.org/landon9999/thallium-relauncher#client) for your Forge 1.12.2 instance, following the instructions to run 1.12.2 on JDK 21+.
2. Make sure OptiFine, Entity Culling, and Particle Culling are not installed; remove their jars from the instance's `mods` folder if present.
3. Download the latest Voxtavium jar from [CurseForge](https://www.curseforge.com/minecraft/mc-mods/voxtavium) or [Codeberg](https://codeberg.org/landon9999/Voxtavium/releases).
4. Place the Voxtavium jar into that instance's `mods` folder.
5. Launch the instance normally with Thallium Relauncher installed.

For help getting set up, join our [Discord server](https://discord.gg/pEXyrPyrYJ).

## License
Voxtavium-authored code is released under the GNU Lesser General Public License version 3. The repository also contains
inherited Embeddium, Oculus/Iris 1.7, Sodium 0.5.11 and earlier, and other third-party code. Those components remain
under their applicable terms; the repository-wide LGPL-3.0 metadata does not replace them. The full GNU license texts
are in `COPYING` and `COPYING.LESSER`.

Portions of the option screen code are based on Reese's Sodium Options by FlashyReese, and are used under the terms of
the [MIT license](https://opensource.org/license/mit), located in `modern/src/main/resources/licenses/rso.txt`.

This project does not include and has no plans to include any code from Sodium 0.6+ or 0.5.12+, as these versions of
Sodium are not available under a free and open-source license.

## AI Disclosure/Credits
AI was used in the development process of this mod, however it does not ever replace a human in the loop verifying all changes made. Likewise this does not mean I support all usage of AI or other issues regarding it. Further info on this can be found on the [wiki](https://wiki.landon9999.me) for all my mods.

With that being said, I'd like to give proper credit to anyone that has helped with Voxtavium as otherwise it would not exist as it is today.

## Credits
### Voxtavium Alpha QA Testers:
- Bouncebot
- Carrots
- EliteMeats
- Hellothere006161
- Kenshii
- [Nischi](https://github.com/Nischhelm)
- WingsofRain

### Other Contributors
- [Foreck](https://www.curseforge.com/members/foreck1/projects), for helping with the concept and design for the Voxtavium mod logo
- The CaffeineMC team, for developing Sodium 0.5.11 and older, and making it open source
- [Coderbot](https://www.curseforge.com/members/coderbot) and [IMS](https://www.curseforge.com/members/ims21), for their work on Iris shaders and the surrounding framework.
- [Asek3](https://www.curseforge.com/members/asek3/projects), for developing Rubidium and previous work on 1.12.2 shader code, the original port of Sodium 0.5 to Forge
- Ven ([@basdxz](https://github.com/basdxz)), for help with translucency sorting, suggesting the general approach for async occlusion culling, and other suggestions during development
- XFactHD, Pepper, CelestialAbyss, [Embeddedt](https://github.com/embeddedt) and anyone else that have contributed to Celeritas development
