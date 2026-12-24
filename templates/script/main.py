import os
import time

for step in range(5):
    print(f"{os.environ['PHONE_PROJECT']} · step {step + 1}/5")
    time.sleep(1)
print("Done!")
