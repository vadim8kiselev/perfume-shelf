"""Playwright acceptance of the fictional catalog through the local gateway."""
import sys
from playwright.sync_api import sync_playwright, expect

base = sys.argv[1].rstrip("/") if len(sys.argv) > 1 else "http://127.0.0.1:8088"

with sync_playwright() as p:
    with p.chromium.launch(headless=True, chromium_sandbox=True) as browser:
        with browser.new_context(viewport={"width": 390, "height": 844}) as context:
            page = context.new_page()
            page.goto(base, wait_until="domcontentloaded")
            expect(page.locator("#session-status")).to_have_text("Anonymous demo session")
            expect(page.locator("#results article")).to_have_count(3)
            page.locator("#note").fill("bergamot")
            page.locator("#brand").fill("Example Atelier")
            page.get_by_role("button", name="Search", exact=True).click()
            expect(page.locator("#results article")).to_have_count(1)
            expect(page.locator("#results article")).to_contain_text("Citrus Switch")
            page.locator("#barcode").fill("2000000000015")
            page.get_by_role("button", name="Find fragrance").click()
            expect(page.locator("#barcode-candidate")).to_contain_text("Citrus Switch")
            expect(page.locator("#collection")).to_be_empty()
            page.get_by_role("button", name="Save to collection Citrus Switch").click()
            expect(page.locator("#collection")).to_contain_text("Citrus Switch")
            expect(page.locator("#preference-map")).to_be_visible()
            expect(page.locator("#preference-reference")).to_have_value("citrus-switch")
            expect(page.locator("#preference-links")).to_contain_text("Quiet Library")
            page.locator("#results").get_by_role("button", name="Get demo quote for Citrus Switch").click()
            expect(page.locator("#quote-status")).to_contain_text("$60.00")
            page.get_by_role("button", name="Place demo order").click()
            expect(page.locator("#orders li")).to_have_count(1)
            expect(page.locator("#orders li")).to_contain_text("$60.00")
            page.reload(wait_until="domcontentloaded")
            expect(page.locator("#orders li")).to_have_count(1)
            expect(page.locator("#collection")).to_contain_text("Citrus Switch")
        with browser.new_context() as separate:
            other = separate.new_page()
            other.goto(base, wait_until="domcontentloaded")
            expect(other.locator("#collection-status")).to_have_text("No saved fragrances yet.")
            expect(other.locator("#orders-status")).to_have_text("No demo orders yet.")
    print("Chromium catalog, explicit barcode save, preference map, quote, order, reload and session isolation passed")
