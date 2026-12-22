"""
Place names and walking directions for the glasses, from OpenStreetMap's free services
(no key needed): Nominatim for names, the FOSSGIS router for routes on foot. The weather
comes from Open-Meteo, also free.
"""
import os
from functools import lru_cache

import httpx

GEOCODER = os.getenv("GEOCODER_URL", "https://nominatim.openstreetmap.org")
ROUTER = os.getenv("WALKING_ROUTER_URL", "https://routing.openstreetmap.de/routed-foot/route/v1/foot")
HEADERS = {"User-Agent": "assistive-glasses-server/1.0"}   # these services refuse unnamed clients


class PlacesError(RuntimeError):
    """The map service couldn't be reached."""


def _get(url: str, **params):
    try:
        response = httpx.get(url, params=params, headers=HEADERS, timeout=8)
        response.raise_for_status()
        return response.json()
    except (httpx.HTTPError, ValueError) as exc:
        raise PlacesError(f"{type(exc).__name__} from the map service") from exc


@lru_cache(maxsize=256)
def _name_of(latitude: float, longitude: float) -> str | None:
    address = _get(f"{GEOCODER}/reverse", lat=latitude, lon=longitude, format="jsonv2", zoom=18).get("address", {})
    spot = next((address[k] for k in ("amenity", "building", "shop", "school", "office", "tourism") if address.get(k)), None)
    area = next((address[k] for k in ("quarter", "neighbourhood", "suburb", "village") if address.get(k)), None)
    city = next((address[k] for k in ("city", "town", "municipality") if address.get(k)), None)
    parts = [p for p in (spot, address.get("road"), area, city) if p]
    return ", ".join(dict.fromkeys(parts))[:100] or None


def place_name(latitude: float, longitude: float) -> str | None:
    """A spoken name for a position: "UCLM, A.C. Cortes Avenue, Mandaue City"."""
    return _name_of(round(latitude, 4), round(longitude, 4))   # about 10 m


def find_place(query: str, near: tuple[float, float] | None = None) -> tuple[str, float, float] | None:
    """The best match for a place name, looking near the wearer first."""
    params = {"q": query, "format": "jsonv2", "limit": 1}
    if near:
        lat, lon = near
        close = _get(f"{GEOCODER}/search", **params, bounded=1,
                     viewbox=f"{lon - 0.3},{lat + 0.3},{lon + 0.3},{lat - 0.3}")   # about 30 km each way
        if close:
            return close[0]["display_name"], float(close[0]["lat"]), float(close[0]["lon"])
    found = _get(f"{GEOCODER}/search", **params)
    return (found[0]["display_name"], float(found[0]["lat"]), float(found[0]["lon"])) if found else None


def _metres(value: float) -> str:
    return f"{value / 1000:.1f} kilometres" if value >= 1000 else f"{max(5, round(value / 5) * 5)} metres"


_COMPASS = ("north", "northeast", "east", "southeast", "south", "southwest", "west", "northwest")


def _step(step: dict) -> str:
    move = step["maneuver"]
    road = f" on {step['name']}" if step.get("name") else ""
    if move["type"] == "arrive":
        return "you arrive"
    if move["type"] == "depart":
        heading = _COMPASS[round(move.get("bearing_after", 0) / 45) % 8]
        return f"walk {heading}{road} for {_metres(step['distance'])}"
    turn = move.get("modifier", "straight")
    turn = "go straight" if turn == "straight" else "turn around" if turn == "uturn" else \
        f"keep {turn.split()[1]}" if turn.startswith("slight") else f"turn {turn}"
    return f"{turn}{road} for {_metres(step['distance'])}"


def walking_directions(start: tuple[float, float], end: tuple[float, float], steps: int = 4) -> str | None:
    """Total distance, time and the next few steps on foot; None if there is no route."""
    data = _get(f"{ROUTER}/{start[1]},{start[0]};{end[1]},{end[0]}", steps="true", overview="false")
    if not data.get("routes"):
        return None
    route = data["routes"][0]
    moves = [_step(s) for leg in route["legs"] for s in leg["steps"]]
    text = (f"{_metres(route['distance'])}, about {max(1, round(route['duration'] / 60))} minutes on foot. "
            f"Next: {'; then '.join(moves[:steps])}.")
    return text + (" More steps follow; ask again on the way." if len(moves) > steps else "")


_SKY = {0: "clear", 1: "mostly clear", 2: "partly cloudy", 3: "cloudy", 45: "foggy", 48: "foggy",
        51: "light drizzle", 53: "drizzle", 55: "heavy drizzle", 61: "light rain", 63: "rain", 65: "heavy rain",
        80: "light showers", 81: "showers", 82: "heavy showers", 95: "thunderstorms",
        96: "thunderstorms", 99: "thunderstorms"}


def weather(latitude: float, longitude: float) -> str:
    """The weather now and the chance of rain for the rest of today and tomorrow."""
    data = _get("https://api.open-meteo.com/v1/forecast", latitude=round(latitude, 2), longitude=round(longitude, 2),
                current="temperature_2m,apparent_temperature,weather_code", timezone="auto", forecast_days=2,
                daily="weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max")
    now, day = data["current"], data["daily"]
    text = (f"Now {_SKY.get(now['weather_code'], 'mixed')}, {round(now['temperature_2m'])} degrees Celsius, "
            f"feels like {round(now['apparent_temperature'])}.")
    for i, name in enumerate(("Today", "Tomorrow")):
        text += (f" {name}: {_SKY.get(day['weather_code'][i], 'mixed')}, {round(day['temperature_2m_min'][i])} to "
                 f"{round(day['temperature_2m_max'][i])} degrees, {day['precipitation_probability_max'][i]} percent chance of rain.")
    return text
