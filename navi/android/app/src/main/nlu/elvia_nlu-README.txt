엘비아 전용 명령 이해 AI (elvia_nlu)

하는 일: 받아쓴 한국어 한 문장을 읽고, 비서·내비가 할 수 있는 명령 중 무엇인지(또는 명령이 아닌지)와 확신, 장소·가수·시각 같은 칸을 돌려준다.
기기 안에서만 돌며 인터넷과 키가 필요 없다. 말한 내용을 저장하거나 보내지 않는다.

만든 방법: KoELECTRA-small-v3를 바탕으로 명령 문장을 학습시키고 8비트로 줄였다(약 15 MB).
  학습 문장: 직접 만든 차량용 명령 문장, MASSIVE 한국어, 챗봇 대화 문장(명령이 아닌 예).
  사용자 음성이나 대화 기록은 쓰지 않았다.
다시 만들기: elvia-assistant 저장소의 tools/nlu427 (gen.py, gen2.py, data.py, train.py, export.py, evalq.py)

출처와 라이선스
  KoELECTRA (github.com/monologg/KoELECTRA) - Apache License 2.0. 이 앱에 맞게 다시 학습시켜 바꾸었다.
  MASSIVE 1.0 한국어 (github.com/alexa/massive, Amazon.com, Inc.) - CC BY 4.0. 일부 문장을 골라 이 앱의 명령 이름으로 바꾸어 학습에 썼다.
  Chatbot_data (github.com/songys/Chatbot_data) - MIT License.
