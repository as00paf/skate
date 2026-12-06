# Third-party notices

Source code vendored into this repository. Dependencies pulled by Gradle carry their own licences and are not listed
here.

## FastNoiseLite 1.1.1

- **Where:** `src/main/kotlin/com/pafoid/skate/engine/procedural/noise/FastNoiseLite.kt`, a Kotlin port of the Java
  version (upstream SHA-256 `e6d7e24cb18498c34c909abfd2cc7aa656872d294bda1dc1bcdb8638d6030d1f`) that gives the same
  output bit for bit (`FastNoiseLiteTest`).
- **Upstream:** https://github.com/Auburn/FastNoiseLite, tag `v1.1.1`.
- **Used by:** `engine/procedural` (`NoiseField`), for terrain and other procedural content (REN-28).
- **Licence:** MIT.

```
MIT License

Copyright(c) 2023 Jordan Peck (jordan.me2@gmail.com)
Copyright(c) 2023 Contributors

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files(the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and / or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions :

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT.IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
```
