#!/usr/bin/env python3
"""Fills a running Tomato Live server with 120 restaurants, their menus and 60 riders, for demonstrations.

    python3 scripts/demo_data.py https://your-app.onrender.com            # everything
    python3 scripts/demo_data.py https://your-app.onrender.com --limit 2  # the first 2 restaurants and riders

Uses only the public API. Running it again adds only what is missing. Every account gets the same random password,
which is written with the emails to demo-accounts.csv. Git ignores that file; keep it private.
Riders are offline until someone signs in as them, because the server only offers orders to riders who send their
position. All names are invented. Needs Python 3.9 or newer and no packages.
"""
import argparse
import csv
import json
import os
import random
import re
import secrets
import sys
import time
import urllib.error
import urllib.request
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

ACCOUNTS = Path(__file__).resolve().parent.parent / "demo-accounts.csv"
WORKERS = 4  # A free server has a tenth of a processor, and other people may be using it.
DISHES_PER_MENU = 7

# Approximate centres of neighbourhoods.
AREAS = {
    "Delhi NCR": """Connaught Place 28.6315 77.2167; Karol Bagh 28.6519 77.1907; Hauz Khas 28.5494 77.2001;
        Saket 28.5245 77.2066; Lajpat Nagar 28.5677 77.2433; Greater Kailash 28.5482 77.2380;
        Nehru Place 28.5494 77.2528; Khan Market 28.6003 77.2270; Chandni Chowk 28.6506 77.2303;
        Paharganj 28.6448 77.2130; Rajouri Garden 28.6425 77.1220; Janakpuri 28.6219 77.0878; Dwarka 28.5921 77.0460;
        Rohini 28.7383 77.0822; Pitampura 28.7033 77.1322; Kamla Nagar 28.6800 77.2040; Civil Lines 28.6767 77.2250;
        Laxmi Nagar 28.6304 77.2773; Mayur Vihar 28.6040 77.2940; Preet Vihar 28.6415 77.2950;
        Vasant Kunj 28.5293 77.1540; Vasant Vihar 28.5603 77.1617; Green Park 28.5585 77.2029;
        Malviya Nagar 28.5355 77.2110; Defence Colony 28.5718 77.2326; Okhla 28.5355 77.2750; Kalkaji 28.5402 77.2590;
        Sarojini Nagar 28.5770 77.1960; Patel Nagar 28.6510 77.1680; Lodhi Colony 28.5850 77.2260;
        Noida Sector 18 28.5708 77.3261; Indirapuram 28.6411 77.3714; Gurugram Cyber City 28.4950 77.0890;
        Gurugram Sector 29 28.4690 77.0630; Munirka 28.5570 77.1740; Ashok Vihar 28.6930 77.1760""",
    "Mumbai": """Colaba 18.9067 72.8147; Fort 18.9340 72.8360; Marine Lines 18.9440 72.8230; Dadar 19.0178 72.8478;
        Lower Parel 18.9953 72.8300; Worli 19.0096 72.8172; Bandra West 19.0596 72.8295; Khar 19.0710 72.8360;
        Juhu 19.1075 72.8263; Andheri West 19.1364 72.8296; Powai 19.1176 72.9060; Goregaon 19.1663 72.8526;
        Malad 19.1860 72.8485; Borivali 19.2307 72.8567; Chembur 19.0522 72.9005; Ghatkopar 19.0860 72.9081;
        Mulund 19.1726 72.9560; Matunga 19.0270 72.8570; Thane West 19.2183 72.9781; Vashi 19.0771 72.9987""",
    "Bengaluru": """Indiranagar 12.9719 77.6412; Koramangala 12.9352 77.6245; HSR Layout 12.9116 77.6389;
        Jayanagar 12.9250 77.5938; JP Nagar 12.9063 77.5857; Basavanagudi 12.9422 77.5738;
        Malleshwaram 13.0031 77.5643; Rajajinagar 12.9915 77.5546; Whitefield 12.9698 77.7500;
        Marathahalli 12.9591 77.6974; Bellandur 12.9304 77.6784; Electronic City 12.8452 77.6602;
        BTM Layout 12.9166 77.6101; MG Road 12.9756 77.6068; Hebbal 13.0358 77.5970; Yelahanka 13.1007 77.5963;
        Banashankari 12.9255 77.5468; Frazer Town 12.9970 77.6130; Sadashivanagar 13.0068 77.5813;
        Domlur 12.9610 77.6387""",
    "Hyderabad": """Banjara Hills 17.4156 78.4347; Jubilee Hills 17.4326 78.4071; Gachibowli 17.4401 78.3489;
        Madhapur 17.4483 78.3915; Charminar 17.3616 78.4747; Secunderabad 17.4399 78.4983; Kukatpally 17.4948 78.3996;
        Begumpet 17.4447 78.4664; Himayatnagar 17.4030 78.4840; Kondapur 17.4622 78.3568; Ameerpet 17.4375 78.4483;
        Abids 17.3930 78.4760""",
    "Pune": """Koregaon Park 18.5362 73.8940; Kothrud 18.5074 73.8077; Baner 18.5590 73.7868; Aundh 18.5580 73.8075;
        Viman Nagar 18.5679 73.9143; Hinjawadi 18.5913 73.7389; Shivajinagar 18.5308 73.8475; Camp 18.5120 73.8790;
        Hadapsar 18.5089 73.9260; Wakad 18.5987 73.7660; Deccan 18.5167 73.8415; Kalyani Nagar 18.5463 73.9033""",
    "Kolkata": """Park Street 22.5550 88.3510; Salt Lake 22.5800 88.4150; Ballygunge 22.5280 88.3650;
        Gariahat 22.5190 88.3660; New Town 22.5810 88.4590; Howrah 22.5900 88.3110; Behala 22.4980 88.3100;
        Shyambazar 22.6010 88.3730; Esplanade 22.5640 88.3520; Jadavpur 22.4990 88.3710""",
    "Chennai": """T Nagar 13.0418 80.2341; Mylapore 13.0336 80.2687; Adyar 13.0067 80.2570; Velachery 12.9815 80.2180;
        Anna Nagar 13.0850 80.2101; Nungambakkam 13.0600 80.2420; Besant Nagar 12.9990 80.2660; Egmore 13.0732 80.2609;
        Guindy 13.0100 80.2120; Porur 13.0380 80.1560""",
}

# Eight restaurant names, then dishes with a usual price in rupees.
KITCHENS = [
    ("""Saffron Courtyard; Copper Handi; Tandoor Tales; The Butter Naan Co; Makhani Lane; Clay Oven Story;
        Punjab Junction Kitchen; Ghee and Grain""",
     """Butter Chicken 340; Dal Makhani 240; Paneer Tikka Masala 280; Garlic Naan 60; Tandoori Chicken 380;
        Kadhai Paneer 270; Amritsari Kulcha 120; Rajma Chawal 180; Malai Kofta 260; Jeera Rice 140; Sweet Lassi 80;
        Gulab Jamun 90"""),
    ("""Dosa Junction 27; Banana Leaf Diaries; Idli and Ivy; Filter Coffee House; Coconut Grove Kitchen; Sambar Street;
        The Crisp Dosa; Malgudi Plate""",
     """Masala Dosa 120; Ghee Podi Idli 90; Medu Vada 80; Rava Onion Dosa 140; Mysore Masala Dosa 150; Ven Pongal 110;
        Tomato Uttapam 130; Bisi Bele Bath 150; Curd Rice 100; Lemon Rice 100; Kesari Bath 70; Filter Coffee 50"""),
    ("""Biryani Darbar 1857; The Dum Pot; Nawabi Handi; Zafrani Rice House; Charcoal and Cardamom; Royal Degh;
        Biryani Blueprint; Pearl City Biryani""",
     """Chicken Dum Biryani 290; Mutton Biryani 390; Vegetable Dum Biryani 220; Egg Biryani 210; Paneer Biryani 250;
        Mirchi ka Salan 110; Chicken 65 240; Mutton Haleem 320; Double ka Meetha 120; Qubani ka Meetha 130;
        Burani Raita 70; Prawn Biryani 420"""),
    ("""Wok This Way Home; Red Lantern Bowl; Chilli Garlic Club; Bamboo Steamer; Noodle Nagar; Dragon and Dumpling;
        Szechuan Station; Ginger Wok""",
     """Veg Hakka Noodles 180; Chilli Chicken 260; Gobi Manchurian 190; Schezwan Fried Rice 200; Chicken Manchow Soup 140;
        Honey Chilli Potato 190; Crispy Chilli Paneer 240; Vegetable Spring Rolls 160; Kung Pao Chicken 290;
        Burnt Garlic Rice 210; American Chopsuey 230; Date Pancake 150"""),
    ("""Momo Monastery; Himalayan Steam; Thukpa Trail; Little Lhasa Kitchen; Cloud Nine Momos; Yak and Yeti Bites;
        The Momo Mill; Mountain Bowl""",
     """Steamed Chicken Momos 140; Fried Veg Momos 130; Pork Momos 180; Chicken Thukpa 190; Veg Thukpa 160;
        Tandoori Momos 170; Cheese Corn Momos 160; Tingmo with Gravy 150; Shapta 260; Laphing 110; Jhol Momos 180;
        Butter Tea 60"""),
    ("""Basil and Brick; Slice of Napoli; Oven Theory; Crust Republic; Mozzarella Mornings; The Dough Room; Pizza Piazza 9;
        Woodfire Wagon""",
     """Margherita Pizza 290; Farmhouse Pizza 360; Pepperoni Pizza 420; Paneer Tikka Pizza 380; Penne Arrabbiata 270;
        Fettuccine Alfredo 310; Garlic Bread with Cheese 160; Bruschetta 180; Mushroom Risotto 340; Lasagne 360;
        Tiramisu 220; Minestrone 170"""),
    ("""Bun Intended Kitchen; Smash and Stack; The Patty Project; Burger Bastion; Grill Street 45; Double Decker Diner;
        Toasted Bun Club; Sizzle Shack""",
     """Classic Chicken Burger 180; Aloo Tikki Burger 110; Double Cheese Smash Burger 290; Crispy Paneer Burger 190;
        Peri Peri Fries 130; Loaded Nachos 200; Chicken Wings 260; Onion Rings 140; Veggie Bean Burger 170;
        Chocolate Shake 160; Lamb Burger 320; Coleslaw 80"""),
    ("""Chaat Chowk Corner; Pani Puri Parlour; Tikki Tales; The Chutney Cart; Meetha Teekha; Golgappa Gully;
        Street Spice Stop; Bhel Bungalow""",
     """Pani Puri 60; Dahi Bhalla 90; Aloo Tikki Chaat 90; Papdi Chaat 80; Raj Kachori 120; Samosa Chaat 90; Bhel Puri 70;
        Sev Puri 80; Chole Bhature 160; Moong Dal Chilla 110; Jalebi 80; Masala Shikanji 50"""),
    ("""Kolhapuri Kadhai; Vada Pav Vibes; Misal Mandal; Sahyadri Swad; The Thecha House; Peshwa Pangat;
        Pav Bhaji Express Way; Maratha Masala Room""",
     """Vada Pav 40; Misal Pav 110; Pav Bhaji 150; Kolhapuri Chicken 310; Sabudana Khichdi 120; Thalipeeth 110;
        Puran Poli 90; Zunka Bhakri 140; Kothimbir Vadi 100; Bharli Vangi 180; Tambda Rassa 220; Solkadhi 60"""),
    ("""Hilsa and Mustard; Kosha Kahini; Babu Moshai Kitchen; The Mishti Room; Howrah Handi; Calcutta Cutlet House;
        Posto Porch; Roshogolla Road""",
     """Kosha Mangsho 380; Shorshe Ilish 450; Luchi with Alur Dom 150; Chingri Malai Curry 430; Kathi Roll 140;
        Aloo Posto 180; Cholar Dal 140; Fish Cutlet 160; Mochar Ghonto 190; Basanti Pulao 180; Mishti Doi 70;
        Rasgulla 60"""),
    ("""Coastal Tide Kitchen; Malabar Mornings; The Prawn Pier; Toddy Tree; Backwater Bowl; Konkan Catch;
        Kudampuli House; Sea Salt and Curry Leaf""",
     """Kerala Fish Curry 340; Appam with Stew 220; Malabar Parotta 50; Beetroot Thoran 130; Prawn Ghee Roast 420;
        Neer Dosa 110; Chicken Sukka 310; Bombil Fry 280; Crab Masala 460; Avial 180; Kadala Curry 150;
        Palada Payasam 120"""),
    ("""Undhiyu Universe; Thali Toran; Khaman Corner; Marwar Mahal Kitchen; The Farsan Shop; Desert Thali Room;
        Kutch and Kathiyawad; Bajra and Beyond""",
     """Gujarati Thali 280; Khaman Dhokla 90; Methi Thepla 100; Dal Baati Churma 260; Gatte ki Sabzi 190; Handvo 110;
        Khandvi 100; Sev Tameta 150; Ker Sangri 220; Pyaaz Kachori 70; Undhiyu 240; Mohanthal 110"""),
    ("""Levant Lane; Falafel Fable; Pita Pocket Theory; The Shawarma Yard; Hummus Habitat; Zaatar and Smoke;
        Kebab Caravan; Olive Souk""",
     """Chicken Shawarma Roll 170; Falafel Wrap 150; Hummus with Pita 190; Mutton Seekh Kebab 320; Chicken Shish Tawook 340;
        Fattoush Salad 180; Mezze Platter 420; Baba Ganoush 190; Lamb Kofta 360; Tabbouleh 170; Baklava 160;
        Mint Lemonade 90"""),
    ("""Green Bowl Bureau; Sprout and Seed; The Salad Studio; Millet and Mint; Leaf and Ladle; Good Gut Kitchen;
        Quinoa Quarter; Fresh Fork Cafe""",
     """Quinoa Khichdi 210; Grilled Chicken Salad 280; Avocado Toast 260; Millet Dosa 150; Paneer Power Bowl 270;
        Smoothie Bowl 240; Roasted Pumpkin Soup 170; Sprouts Salad 150; Oats Idli 120; Hung Curd Sandwich 160;
        Green Detox Juice 120; Fruit and Nut Muesli 190"""),
    ("""Sugar Story Bakes; The Kulfi Cart; Waffle Weather; Cocoa Chapter; Rabri Republic; Frosting and Fig;
        Sundae School; Cardamom Crumbs""",
     """Chocolate Truffle Pastry 130; Red Velvet Cupcake 110; Belgian Waffle 200; Malai Kulfi 90; Rabri Falooda 150;
        Blueberry Cheesecake 240; Brownie with Ice Cream 190; Gajar Halwa 130; Rasmalai 110; Banana Walnut Cake 140;
        Mango Sundae 180; Cinnamon Roll 150"""),
]

FIRST = """Aarav Ishaan Kabir Rohan Vikram Arjun Neel Dev Imran Farhan Joseph Karthik Manoj Pradeep Ramesh Sanjay Tarun
    Uday Yusuf Zubin Ananya Diya Kavya Meera Nisha Pooja Riya Sana Tara Zoya""".split()
LAST = """Sharma Khan Reddy Iyer Das Patil Singh Fernandes Nair Gupta Shaikh Rao Bose Kulkarni Yadav Thomas Verma Pillai
    Mehta Chauhan""".split()
RIDERS_PER_CITY = {"Delhi NCR": 18, "Mumbai": 10, "Bengaluru": 10, "Hyderabad": 6, "Pune": 6, "Kolkata": 5, "Chennai": 5}


def parts(text):
    return [" ".join(part.split()) for part in text.split(";")]


def plan():
    """The same restaurants, menus and riders every time, so a second run finds what the first one made."""
    chance = random.Random(2026)
    places = []
    for city, text in AREAS.items():
        for part in parts(text):
            area, lat, lng = part.rsplit(" ", 2)
            places.append((city, area, float(lat), float(lng)))
    restaurants, used = [], set()
    for i, (city, area, lat, lng) in enumerate(places):
        names, dishes = KITCHENS[i % len(KITCHENS)]
        level = chance.uniform(0.85, 1.25)
        while (chosen := tuple(sorted(chance.sample(parts(dishes), DISHES_PER_MENU)))) in used:
            pass
        used.add(chosen)
        menu = {}
        for dish in chosen:
            name, price = dish.rsplit(" ", 1)
            menu[name] = 5 * round(int(price) * level / 5)
        restaurants.append({
            "role": "RESTAURANT", "name": f"{parts(names)[i // len(KITCHENS)]}, {area}", "city": city, "menu": menu,
            "location": {"lat": round(lat + chance.uniform(-0.004, 0.004), 5),
                         "lng": round(lng + chance.uniform(-0.004, 0.004), 5)}})
    names = [f"{first} {last}" for first in FIRST for last in LAST]
    cities = [city for city, count in RIDERS_PER_CITY.items() for _ in range(count)]
    riders = [{"role": "RIDER", "name": name, "city": city}
              for name, city in zip(chance.sample(names, len(cities)), cities)]
    for account in restaurants + riders:
        slug = re.sub("[^a-z0-9]+", "-", account["name"].lower()).strip("-")
        account["email"] = f"{slug}@{account['role'].lower()}.example"
    check(restaurants, riders)
    return restaurants, riders


def check(restaurants, riders):
    """Accounts cannot be deleted in the app, so mistakes must show before anything is created."""
    assert len(restaurants) == 120 and len(riders) == 60
    assert len({a["email"] for a in restaurants + riders}) == 180
    assert len({r["name"].split(",")[0] for r in restaurants}) == 120
    assert len({(r["location"]["lat"], r["location"]["lng"]) for r in restaurants}) == 120
    assert len({tuple(r["menu"]) for r in restaurants}) == 120, "two restaurants have the same dishes"
    assert all(len(r["menu"]) == DISHES_PER_MENU and min(r["menu"].values()) >= 30 for r in restaurants)
    assert all(len(a["name"]) <= 100 for a in restaurants + riders)


class Refused(Exception):
    def __init__(self, status, text):
        super().__init__(f"{status} {text[:200]}")
        self.status = status


class Server:
    def __init__(self, address):
        self.address = address.rstrip("/")

    def call(self, method, path, body=None, token=None):
        headers = {"Content-Type": "application/json", **({"Authorization": f"Bearer {token}"} if token else {})}
        data = None if body is None else json.dumps(body).encode()
        request = urllib.request.Request(self.address + path, data, headers, method=method)
        try:
            with urllib.request.urlopen(request, timeout=150) as answer:
                return json.load(answer)
        except urllib.error.HTTPError as error:
            raise Refused(error.code, error.read().decode(errors="replace")) from None

    def account(self, account, password):
        """Registers, or signs in when an earlier run already registered."""
        body = {key: account[key] for key in ("email", "name", "role", "location") if key in account}
        try:
            return self.call("POST", "/api/v1/auth/register", {**body, "password": password})
        except Refused as refused:
            if refused.status != 409:
                raise
        return self.call("POST", "/api/v1/auth/login", {"email": account["email"], "password": password})

    def create(self, account, password):
        """Tries again after a lost connection. Looking first at what exists keeps that from adding anything twice."""
        for attempt in range(4):
            try:
                me = self.account(account, password)
                if "menu" in account:
                    path = f"/api/v1/restaurants/{me['id']}/menu"
                    have = {item["name"] for item in self.call("GET", path, token=me["token"])["items"]}
                    for name, price in account["menu"].items():
                        if name not in have:
                            self.call("POST", path, {"name": name, "price": price}, me["token"])
                return None
            except (Refused, OSError, ValueError) as error:
                if isinstance(error, Refused) and error.status < 500:
                    return f"{account['name']}: {error}"
                problem = f"{account['name']}: {error}"
                time.sleep(2 ** attempt)
        return problem


def saved_password(accounts):
    """Saved before the first account exists, so no account is ever left without a known password."""
    if ACCOUNTS.exists():
        with ACCOUNTS.open(newline="") as file:
            return next(csv.DictReader(file))["password"]
    password = secrets.token_urlsafe(12)
    with os.fdopen(os.open(ACCOUNTS, os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600), "w", newline="") as file:
        writer = csv.writer(file)
        writer.writerow(["role", "city", "name", "email", "password"])
        writer.writerows([a["role"], a["city"], a["name"], a["email"], password] for a in accounts)
    return password


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("address")
    parser.add_argument("--limit", type=int, help="only the first N restaurants and N riders")
    options = parser.parse_args()
    restaurants, riders = plan()
    password = saved_password(restaurants + riders)
    accounts = restaurants[:options.limit] + riders[:options.limit]

    server, begin = Server(options.address), time.monotonic()
    server.call("GET", "/actuator/health")  # Wakes a sleeping server before several requests arrive at once.
    problems = []
    with ThreadPoolExecutor(WORKERS) as pool:
        for done, problem in enumerate(pool.map(lambda a: server.create(a, password), accounts), 1):
            if problem:
                problems.append(problem)
            if done % 20 == 0 or done == len(accounts):
                print(f"{done} of {len(accounts)} accounts, {time.monotonic() - begin:.0f} s", flush=True)
    print(f"{len(accounts) - len(problems)} ready, {len(problems)} failed. Emails and password: {ACCOUNTS.name}")
    print(*problems, sep="\n")
    return bool(problems)


if __name__ == "__main__":
    sys.exit(main())
