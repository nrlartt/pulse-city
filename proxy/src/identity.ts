const packageName = "com.pulsecity.app";
const releaseFingerprint = "6B:18:D2:68:3B:29:38:79:2B:B3:E7:3C:8E:C8:60:42:B0:94:6E:DA:18:86:C5:0D:8A:50:FA:5D:17:BE:3F:BE";
const launcherWebp = "UklGRgQFAABXRUJQVlA4IPgEAADQGQCdASpsAGwAPi0WiEMhoSESrP48GALEsoBpkOrwDy3pX/I7jAgeGB4KvWl54DTQPQA8tn2RP2+9LS6HSLu8vvGnHPOrlI1yrPH7WewNutx679kZW0GVXwa9WpR++pPipaqU0/W3t8VwtL3DWXCdDf88Yrfxu5zC/9c/l/lfIw9x91Oh/xbV8PdniJqYMU4KclqyeKZLEQl9EJaAc9F/FPI/0DVo3ha6LatDn2FtNQB45F2xdtfUbMqbXUK0A1xErsdVS9gCXthAi1SVZccXvyDLMjyJ8AD+/toN8TtkmEZtrumP4CeoRDAtpCYFCJXV6VoZKuvUIT6EEiBYAEm2q6cy0MVT0zoF+e67iBEXyjEFowEEZAlaf7YCKqzCHMmv9iJtUfuR0rq6e8FF9nL3p/d4IMaFONItLVN0QpxMmEPhcbvsqjopR7wAn2sRHv1jtM6VfgOIEj6IAnimY5cN4Pa+uzciNVRjtUmvzuy1FiDbJ0hnPqQba7s+bgjTHvA2BOR3Jr3jNXKITEtqCX/+Er/z8f9dJf88v+8rN1+0bt6Pnyb3quVv7/kPy4dcNq+y6AAl5O0De9f9vMvvRL1Gg89wJPP180vto2u8uVKa/8h4A7vX2m3yFwUa/Xi2X69jdG2PuwBsWJxs1YAzhzCLvdeKPodXkskhEpybL6r26Ri2V//yeI/WeKdOYAGu53wx93VZDluHB3OK3/xRWLECABreL/QsI/FaIJ5yvS3hMJ9YtDrYhhze9qG/rtbSmmYi93Kz1Tfxl5Eo+O96v0e1QA2Yqv9XWIYjHiazTjC+bZ3cAY97EO1ZlSQKSN8/GKpAPnLYoxSvtYveWHtu1UPKRo4uXXHG3AuUcj3saHCFqqeO9PLQkX+JNDzjjxyLYrb/q7/vykXZSH+j52gtP2WWLez8F7gnzOy3gYfa/xOanfR89OVvC8ieoRW8GnmPzseZcq9hEpLea2gE7Zvf7jGfvKt+k2IJhlxYnfl7E8FwA266h9QW6IQPqP33/FraTrrFT/C1o/cgiAnNO3gqJu0xzAZcI+MRgD7n7PTwnMM0gCzMCclGp5fOP1wZKLrX62hUxX21llVgSgD49aU+G1dmyosiV4G19zNlvu/iivGKyb/zj468f7O7Eiv17u3Buc/f/Hrf5ndStggcE3MRP+f6LpTCyOxzRki5qveQLKWErbtnighshZzY+AktiJxSokUGzm+WwYex3czOQYBl89JFwqz+nr3v+SAzI2Fbpg8CU2BaR2dLw+jDl8DacFdwvyC1GF2w127fyLY0Jge3P/z9SBZI0hhtMMP2rlvtbJHobld8v7qnUi+U39R0E58cnMU3HTZk0P1iIJrsPoDdpWDZCbblDTPTETmjcGZxmIX/isqloLvJUNn5aqtNWqEjYEGzB8niY5hH6T35daMnX1GSEl+dccL9pPwEWaRFCxyGch3tWJRhe3X3RYLXnHNpfqJdrZp5yW4Q8qzR8ZeOXDVN43hJjznlPt1tc8JuxKbz/up0zR0vgQ3Syr+qkq5A4zseW0ymqncd34nvbw9/PQQpbwtGwn0q/8QNcFXhCOxVCHjVRmm/qC1tJJl5WdHATmTnb8INEEKIAa9LAFDQeo5f0i4jEI9eE33XCpjU9tPqRjr1teIaCCzyd9B9rlfssN2OwVeXMUhCqxZgADRKGMQkLxtUFkAAAAA=";

const home = `<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<link rel="icon" href="/icon.webp" type="image/webp">
<title>Pulse City</title>
</head>
<body>
<main>
<img src="/icon.webp" width="48" height="48" alt="">
<h1>Pulse City</h1>
<p>A live Android wallpaper that maps Solana pools to a city.</p>
<p>Data by CoinGecko</p>
</main>
</body>
</html>`;

export function identityResponse(path: string): Response | undefined {
  if (path === "/.well-known/assetlinks.json") {
    return Response.json([{
      relation: ["delegate_permission/common.handle_all_urls"],
      target: {
        namespace: "android_app",
        package_name: packageName,
        sha256_cert_fingerprints: [releaseFingerprint],
      },
    }], { headers: { "Cache-Control": "public, max-age=300", "X-Content-Type-Options": "nosniff" } });
  }
  if (path === "/icon.webp") {
    const bytes = Uint8Array.from(atob(launcherWebp), (c) => c.charCodeAt(0));
    return new Response(bytes, { headers: { "Content-Type": "image/webp", "Cache-Control": "public, max-age=86400" } });
  }
  if (path === "/") {
    return new Response(home, {
      headers: {
        "Content-Type": "text/html; charset=utf-8",
        "Content-Security-Policy": "default-src 'none'; img-src 'self'; frame-ancestors 'none'",
        "X-Content-Type-Options": "nosniff",
        "Cache-Control": "public, max-age=300",
      },
    });
  }
}
