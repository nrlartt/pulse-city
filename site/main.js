const scenes = {
  coast: {
    title: "Pacific Coast",
    description: "Forest-covered cliffs descend into a misty harbor.",
    alt: "Coastal forest and sea in the Pacific Coast wallpaper artwork",
  },
  alpine: {
    title: "Alpine Lake",
    description: "Glacial peaks rise above a quiet blue lake.",
    alt: "Blue lake and layered mountains in the Alpine Lake wallpaper artwork",
  },
  aurora: {
    title: "Aurora Fjord",
    description: "Jade aurora lights a northern fjord and its icy shore.",
    alt: "Jade northern lights above a fjord in the Aurora Fjord wallpaper artwork",
  },
  eclipse: {
    title: "Eclipse Atlas",
    description: "An annular eclipse casts bronze light across the horizon.",
    alt: "An annular eclipse above a bronze horizon in the Eclipse Atlas wallpaper artwork",
  },
};

const image = document.querySelector("#scene-image");
const title = document.querySelector("#scene-title");
const description = document.querySelector("#scene-detail");
const controls = [...document.querySelectorAll("[data-scene]")];

for (const button of controls) {
  button.addEventListener("click", () => {
    const key = button.dataset.scene;
    const scene = scenes[key];
    image.src = `media/${key}.webp`;
    image.alt = scene.alt;
    title.textContent = scene.title;
    description.textContent = scene.description;
    for (const control of controls) {
      control.setAttribute("aria-pressed", String(control === button));
    }
  });
}
