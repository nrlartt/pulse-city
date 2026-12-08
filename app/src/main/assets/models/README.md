# City models

Replace `tower.gltf` to change the instanced building forms and `beacon.gltf` to change the rooftop transmitter. Keep each model's name and export glTF 2.0 in separate or embedded form. Place any external `.bin` beside its `.gltf`.

Use a single mesh with applied object transforms, Y up in the export, triangulated faces, and a simple outward-facing silhouette. Polygon shading comes from the mesh normals. The renderer centers each axis at the mesh bounds and scales the bounds to a unit cube. The building's volume and liquidity then set the height and footprint independently of the base mesh. Use flat front and side faces if you want straight window rows.

The renderer applies window, trim, lighting, and risk shading from the market data. Keep the replacement geometry lightweight. Each tower is drawn once or twice per pool, depending on its crown.
