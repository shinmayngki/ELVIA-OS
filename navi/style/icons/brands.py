"""프랜차이즈 브랜드 색 아이콘

로고·글자 모양은 쓰지 않는다 (상표). 업종 아이콘(편의점·카페·음식·주유) 그대로 두고
바탕색만 브랜드 느낌의 색으로 바꾸고, 지도 글자는 지점명을 뺀 브랜드 이름만 짧게 보여준다.
나중에 브랜드와 제휴해 로고 사용 허락을 받으면 이 표의 아이콘만 로고 이미지로 바꾸면 된다.

각 항목: (아이콘 id, 지도 표시 이름, 업종 글리프, 바탕색, 이름에 들어가는 글자들, 적용할 분류)
  - 분류: 상가정보 icon 값(poi-cafe/poi-food/poi-shop) 또는 OSM 주유소(poi-fuel)
  - 위에서부터 먼저 맞는 것 하나만 적용 (예: 이마트24를 이마트보다 위에)
"""

BRANDS = [
    # 편의점
    ("b-gs25", "GS25", "shop", "#1EA0DA", ["GS25", "지에스25"], "poi-shop"),
    ("b-cu", "CU", "shop", "#7E3FA6", ["CU", "씨유"], "poi-shop"),
    ("b-7eleven", "세븐일레븐", "shop", "#E8611E", ["세븐일레븐", "7-ELEVEN", "7-Eleven"], "poi-shop"),
    ("b-emart24", "이마트24", "shop", "#F2B705", ["이마트24", "emart24"], "poi-shop"),
    ("b-ministop", "미니스톱", "shop", "#1F4E9E", ["미니스톱"], "poi-shop"),
    # 마트·생활
    ("b-emart", "이마트", "shop", "#F2B705", ["이마트"], "poi-shop"),
    ("b-homeplus", "홈플러스", "shop", "#E1251B", ["홈플러스"], "poi-shop"),
    ("b-lottemart", "롯데마트", "shop", "#E5101A", ["롯데마트"], "poi-shop"),
    ("b-costco", "코스트코", "shop", "#1A5DAB", ["코스트코"], "poi-shop"),
    ("b-daiso", "다이소", "shop", "#E5101A", ["다이소"], "poi-shop"),
    ("b-oliveyoung", "올리브영", "shop", "#8DBF2E", ["올리브영"], "poi-shop"),
    # 카페
    ("b-starbucks", "스타벅스", "cafe", "#0B7A50", ["스타벅스"], "poi-cafe"),
    ("b-twosome", "투썸플레이스", "cafe", "#B3192E", ["투썸"], "poi-cafe"),
    ("b-ediya", "이디야커피", "cafe", "#1C2C6E", ["이디야"], "poi-cafe"),
    ("b-mega", "메가커피", "cafe", "#F2C200", ["메가엠지씨", "메가MGC", "메가커피"], "poi-cafe"),
    ("b-paik", "빽다방", "cafe", "#F4C300", ["빽다방"], "poi-cafe"),
    ("b-compose", "컴포즈커피", "cafe", "#F0B800", ["컴포즈"], "poi-cafe"),
    ("b-hollys", "할리스", "cafe", "#C21B2C", ["할리스"], "poi-cafe"),
    ("b-coffeebean", "커피빈", "cafe", "#5A2D82", ["커피빈"], "poi-cafe"),
    ("b-paulbassett", "폴바셋", "cafe", "#2B2B2B", ["폴바셋"], "poi-cafe"),
    # 패스트푸드·빵
    ("b-mcdonalds", "맥도날드", "food", "#D9261C", ["맥도날드"], "poi-food"),
    ("b-lotteria", "롯데리아", "food", "#E1001A", ["롯데리아"], "poi-food"),
    ("b-burgerking", "버거킹", "food", "#D62300", ["버거킹"], "poi-food"),
    ("b-kfc", "KFC", "food", "#C8102E", ["KFC", "케이에프씨"], "poi-food"),
    ("b-momstouch", "맘스터치", "food", "#F08A00", ["맘스터치"], "poi-food"),
    ("b-parisbaguette", "파리바게뜨", "food", "#1E3C8C", ["파리바게뜨", "파리바게트"], "poi-food"),
    ("b-touslesjours", "뚜레쥬르", "food", "#2E7D32", ["뚜레쥬르"], "poi-food"),
    ("b-baskin", "배스킨라빈스", "food", "#E0457B", ["배스킨", "베스킨"], "poi-food"),
    ("b-dunkin", "던킨", "food", "#F2771E", ["던킨"], "poi-food"),
    # 주유소 (OSM 이름) — 주유소는 지점 이름도 쓸모 있어서 이름은 그대로 둔다
    ("b-gscaltex", None, "fuel", "#0E9F6E", ["GS칼텍스", "GS 칼텍스", "GS주유소"], "poi-fuel"),
    ("b-sk", None, "fuel", "#E8382B", ["SK", "에스케이"], "poi-fuel"),
    ("b-soil", None, "fuel", "#F2B705", ["S-OIL", "S-Oil", "에쓰오일", "S오일"], "poi-fuel"),
    ("b-hyundaioil", None, "fuel", "#1559A8", ["현대오일뱅크", "오일뱅크"], "poi-fuel"),
    ("b-altteul", None, "fuel", "#2E9B66", ["알뜰"], "poi-fuel"),
]


def is_light(hexc):
    r, g, b = (int(hexc[i:i + 2], 16) for i in (1, 3, 5))
    return (0.299 * r + 0.587 * g + 0.114 * b) > 175
