// Presentation: menu and dialog visibility. No API, persistence, filtering or business actions.
document.addEventListener("click", event => {
    const button = event.target.closest("[data-ui-menu], [data-ui-dialog], [data-ui-close]");
    if (!button) return;
    const dialog = document.getElementById("ui-confirm");
    if (button.hasAttribute("data-ui-dialog")) dialog.showModal();
    if (button.hasAttribute("data-ui-close")) dialog.close();
    if (button.hasAttribute("data-ui-menu")) {
        const expanded = document.getElementById("admin-sidebar").classList.toggle("is-open");
        button.setAttribute("aria-expanded", String(expanded));
    }
});
// Form của bản xem trước không gửi đi; form đã nối dữ liệu thật đánh dấu data-real.
document.addEventListener("submit", event => {
    if (!event.target.hasAttribute("data-real")) event.preventDefault();
});
document.addEventListener("keydown", event => {
    if (event.key !== "Escape") return;
    document.getElementById("admin-sidebar")?.classList.remove("is-open");
    document.querySelector("[data-ui-menu]")?.setAttribute("aria-expanded", "false");
});
