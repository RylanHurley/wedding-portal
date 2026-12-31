"""Two made-up weddings and a made-up business, so every page has something on it."""

from datetime import date, timedelta
from decimal import Decimal
from io import BytesIO
from uuid import UUID

from PIL import Image

from portal import documents, files, links, notes, payments, people, questions, site, tasks, weddings
from portal.context import Portal
from portal.people import GOOGLE, GoogleAccount
from portal.weddings import Audience

ABOUT = """We plan weddings that feel like the two of you, from the first idea to the last dance.

Everything lives in one private place, so you always know what's next."""


def sign_in(portal: Portal, name: str) -> tuple[UUID, str]:
    """Who they are and their sign-in cookie, as if Google had just sent them back."""
    email = f"{name.lower()}@example.com"
    with portal.db.transaction() as conn:
        person = people.with_google(
            conn, GoogleAccount(GOOGLE, name, email, True, name), portal.settings.admin_email
        ).person_id
        return person, people.start_sign_in(conn, person, email, None)


def start(portal: Portal) -> None:
    today = portal.settings.today()
    sofia, _ = sign_in(portal, "Sofia")
    with portal.db.transaction() as conn:
        first = weddings.create(conn, "Sofia & James", date(2027, 6, 19), today)
        second = weddings.create(conn, "Priya & Dan", date(2027, 8, 7), today)
        tasks.add(conn, first, "Send the final guest count", today + timedelta(days=12), True)
        tasks.add(conn, first, "Choose your ceremony readings", today + timedelta(days=40), True)
        tasks.add(conn, first, "Pick your colors", None, True)
        for task in tasks.of_couple(conn, first):
            if task.due_date is None:
                tasks.set_done(conn, first, task.id, True)
        weddings.change(conn, first, "Sofia & James", date(2027, 6, 19), "The Glasshouse, 4:00 pm", today)
        links.add(conn, first, "Open the board in Canva", "https://www.canva.com", Audience.COUPLE)
        payments.add(conn, first, "Deposit", Decimal(500), today - timedelta(days=30))
        payments.set_received(conn, first, payments.of(conn, first, today)[0].id, True, today)
        payments.add(conn, first, "Final payment", Decimal(1500), date(2027, 5, 19))
        tasks.add(conn, first, "Book the florist", today - timedelta(days=2), False)
        tasks.add(conn, second, "Tour two venues", today + timedelta(days=5), False)
        questions.ask(conn, first, "Who is walking you down the aisle?")
        questions.ask(conn, first, "Do any guests have food allergies?")
        allergies = next(q for q in questions.of(conn, first, portal.settings.time_zone) if "allergies" in q.words)
        questions.answer(conn, first, allergies.id, sofia, "Two gluten free and one peanut allergy.", None)
        notes.add(conn, first, "Outdoor ceremony. Ask about a tent before spring.")

        timeline = documents.create(conn, first, "Wedding day timeline")
        documents.change_settings(conn, first, timeline, "Wedding day timeline", Audience.COUPLE, False)
        documents.publish(conn, first, timeline, "2:00  Photos\n3:30  Guests arrive\n4:00  Ceremony\n5:00  Dinner")
        documents.save_draft(conn, first, timeline, "2:00  Photos\n3:30  Guests arrive\n4:30  Ceremony\n5:30  Dinner")
        contract = documents.create(conn, first, "Planning agreement")
        documents.change_settings(conn, first, contract, "Planning agreement", Audience.COUPLE, True)
        documents.publish(conn, first, contract, "Sample agreement text for the local version.")
        weddings.join(conn, sofia, weddings.get(conn, first).join_code)
        site.save(
            conn,
            name="Juniper & Vale",
            tagline="Weddings and private events",
            about=ABOUT,
            email="hello@example.com",
            phone="(555) 010-0199",
            instagram="https://www.instagram.com/example",
            facebook="https://www.facebook.com/example",
            tiktok="https://www.tiktok.com/@example",
        )
    for name, light, dark in (
        ("Garden roses.png", "#edbdc5", "#7d9883"),
        ("Candlelight.png", "#e9b865", "#4a3c36"),
        ("Linen.png", "#f3e9d8", "#c7a47a"),
    ):
        made = files.add(portal.db, first, name, picture(light, dark))
        with portal.db.transaction() as conn:
            files.share(conn, first, made, Audience.COUPLE)
    site.change_photo(portal.db, picture("#f1d9c9", "#5e7f6b"))


def picture(light: str, dark: str) -> BytesIO:
    """A made-up photo: one color fading into another, corner to corner."""
    down = Image.linear_gradient("L").resize((900, 700))
    across = Image.linear_gradient("L").rotate(90).resize((900, 700))
    fade = Image.blend(down, across, 0.5)
    saved = BytesIO()
    Image.composite(Image.new("RGB", fade.size, dark), Image.new("RGB", fade.size, light), fade).save(saved, "png")
    saved.seek(0)
    return saved
