# Lista os números primos até 200
def primo(n):
    return n > 1 and all(n % d for d in range(2, int(n ** 0.5) + 1))

print(*[n for n in range(200) if primo(n)])
