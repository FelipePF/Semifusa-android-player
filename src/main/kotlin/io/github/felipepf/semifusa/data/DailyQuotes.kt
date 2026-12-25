package io.github.felipepf.semifusa.data

import androidx.compose.runtime.Immutable
import java.time.LocalDate
import java.util.Locale

@Immutable
data class DailyQuote(
    val textPt: String,
    val textEn: String,
    val author: String,
) {
    fun localizedText(locale: Locale = Locale.getDefault()): String {
        return if (locale.language.equals("pt", ignoreCase = true)) textPt else textEn
    }
}

object DailyQuotes {

    val all: List<DailyQuote> = listOf(
        // === MÚSICA & ÁUDIO (45) ===
        DailyQuote(
            "A música pode mudar o mundo.",
            "Music can change the world.",
            "Ludwig van Beethoven",
        ),
        DailyQuote(
            "A música não está nas notas, mas no silêncio entre elas.",
            "The music is not in the notes, but in the silence between.",
            "Wolfgang Amadeus Mozart",
        ),
        DailyQuote(
            "O objetivo e o fim último de toda música deve ser a elevação do espírito.",
            "The aim and final end of all music should be none other than the refreshment of the soul.",
            "Johann Sebastian Bach",
        ),
        DailyQuote(
            "A simplicidade é a conquista final.",
            "Simplicity is the final achievement.",
            "Frédéric Chopin",
        ),
        DailyQuote(
            "A música é o silêncio entre as notas.",
            "Music is the silence between the notes.",
            "Claude Debussy",
        ),
        DailyQuote(
            "Minha música é melhor compreendida por crianças e animais.",
            "My music is best understood by children and animals.",
            "Igor Stravinsky",
        ),
        DailyQuote(
            "A tradição não é a adoração das cinzas, mas a preservação do fogo.",
            "Tradition is not the worship of ashes, but the preservation of fire.",
            "Gustav Mahler",
        ),
        DailyQuote(
            "Não tema os erros. Eles não existem.",
            "Do not fear mistakes. There are none.",
            "Miles Davis",
        ),
        DailyQuote(
            "Você pode tocar um cadarço se for sincero.",
            "You can play a shoestring if you're sincere.",
            "John Coltrane",
        ),
        DailyQuote(
            "Se soa bem, então é bom.",
            "If it sounds good, it is good.",
            "Duke Ellington",
        ),
        DailyQuote(
            "Os músicos não se aposentam; eles param quando não há mais música dentro deles.",
            "Musicians don't retire; they stop when there's no more music in them.",
            "Louis Armstrong",
        ),
        DailyQuote(
            "A única coisa melhor do que cantar é cantar mais.",
            "The only thing better than singing is more singing.",
            "Ella Fitzgerald",
        ),
        DailyQuote(
            "Eu lhe direi o que é liberdade para mim: não ter medo.",
            "I'll tell you what freedom is to me: no fear.",
            "Nina Simone",
        ),
        DailyQuote(
            "Deixe espaço para a mágica acontecer no estúdio.",
            "Leave space for God to walk through the room.",
            "Quincy Jones",
        ),
        DailyQuote(
            "A música é a coisa mais próxima que existe da magia.",
            "Music is the closest thing to magic.",
            "Ray Charles",
        ),
        DailyQuote(
            "Uma coisa boa sobre a música é que, quando ela bate, você não sente dor.",
            "One good thing about music, when it hits you, you feel no pain.",
            "Bob Marley",
        ),
        DailyQuote(
            "Eu não vou ser um astro do rock. Eu vou ser uma lenda.",
            "I won't be a rock star. I will be a legend.",
            "Freddie Mercury",
        ),
        DailyQuote(
            "O amanhã pertence àqueles que conseguem ouvi-lo chegar.",
            "Tomorrow belongs to those who can hear it coming.",
            "David Bowie",
        ),
        DailyQuote(
            "A música não mente. Se há algo a ser mudado neste mundo, só pode acontecer através da música.",
            "Music doesn't lie. If there is something to be changed in this world, it can only happen through music.",
            "Jimi Hendrix",
        ),
        DailyQuote(
            "A vida é aquilo que acontece enquanto você está ocupado fazendo outros planos.",
            "Life is what happens to you while you're busy making other plans.",
            "John Lennon",
        ),
        DailyQuote(
            "No final, o amor que você recebe é igual ao amor que você dá.",
            "In the end, the love you take is equal to the love you make.",
            "Paul McCartney",
        ),
        DailyQuote(
            "Todas as coisas precisam passar.",
            "All things must pass.",
            "George Harrison",
        ),
        DailyQuote(
            "Querer ser outra pessoa é um desperdício de quem você é.",
            "Wanting to be someone else is a waste of the person you are.",
            "Kurt Cobain",
        ),
        DailyQuote(
            "Uma mente é como um paraquedas: não funciona se não estiver aberta.",
            "A mind is like a parachute. It doesn't work if it is not open.",
            "Frank Zappa",
        ),
        DailyQuote(
            "Honre o seu erro como uma intenção oculta.",
            "Honor thy error as a hidden intention.",
            "Brian Eno",
        ),
        DailyQuote(
            "Se algo precisa ser dito, a música consegue dizê-lo melhor do que as palavras.",
            "If something needs to be said, music can say it better than words.",
            "Hans Zimmer",
        ),
        DailyQuote(
            "A música exige dedicação total; é preciso ouvir o silêncio antes de escrever.",
            "Music requires total dedication; you must listen to silence before writing.",
            "Ennio Morricone",
        ),
        DailyQuote(
            "A arte é longa, a vida é curta.",
            "Ars longa, vita brevis.",
            "Ryuichi Sakamoto",
        ),
        DailyQuote(
            "A música é um mundo dentro de si mesma, com uma linguagem que todos compreendemos.",
            "Music is a world within itself, with a language we all understand.",
            "Stevie Wonder",
        ),
        DailyQuote(
            "Apesar de tudo, ninguém pode ditar quem você é para os outros.",
            "Despite everything, no one can dictate who you are to other people.",
            "Prince",
        ),
        DailyQuote(
            "A música faz muitas coisas para muitas pessoas; ela é transportadora, ela eleva.",
            "Music does a lot of things for a lot of people. It's transporting, for sure.",
            "Aretha Franklin",
        ),
        DailyQuote(
            "Para alcançar grandes coisas, duas coisas são necessárias: um plano e tempo insuficiente.",
            "To achieve great things, two things are needed: a plan, and not quite enough time.",
            "Leonard Bernstein",
        ),
        DailyQuote(
            "A música é o caminho divino para dizer coisas belas e poéticas ao coração.",
            "Music is the divine way to tell beautiful, poetic things to the heart.",
            "Pablo Casals",
        ),
        DailyQuote(
            "A paixão é uma grande força que liberta a criatividade.",
            "Passion is one great force that unleashes creativity.",
            "Yo-Yo Ma",
        ),
        DailyQuote(
            "A verdadeira essência do jazz está no momento presente.",
            "The real essence of jazz is being in the moment.",
            "Herbie Hancock",
        ),
        DailyQuote(
            "O bonito de aprender é que ninguém pode tirar isso de você.",
            "The beautiful thing about learning is nobody can take it away from you.",
            "B.B. King",
        ),
        DailyQuote(
            "Há uma diferença entre ouvir música e senti-la.",
            "There is a difference between listening to music and feeling it.",
            "Carlos Santana",
        ),
        DailyQuote(
            "O público vem por último; faça primeiro algo que emocione você.",
            "The audience comes last; make something that moves you first.",
            "Rick Rubin",
        ),
        DailyQuote(
            "Ninguém é você, e esse é o seu maior poder.",
            "No one is you, and that is your power.",
            "Dave Grohl",
        ),
        DailyQuote(
            "O Brasil não é para principiantes.",
            "Brazil is not for beginners.",
            "Tom Jobim",
        ),
        DailyQuote(
            "Apesar de você, amanhã há de ser outro dia.",
            "In spite of you, tomorrow will be another day.",
            "Chico Buarque",
        ),
        DailyQuote(
            "Eu quero cantar até o último fôlego.",
            "I want to sing until my last breath.",
            "Elis Regina",
        ),
        DailyQuote(
            "Cada um sabe a dor e a delícia de ser o que é.",
            "Each one knows the pain and the delight of being who they are.",
            "Caetano Veloso",
        ),
        DailyQuote(
            "Quem acredita sempre alcança.",
            "Whoever believes always achieves.",
            "Renato Russo",
        ),
        DailyQuote(
            "A música é a taquigrafia da emoção.",
            "Music is the shorthand of emotion.",
            "Liev Tolstói",
        ),

        // === LIVROS & LITERATURA (40) ===
        DailyQuote(
            "Cada qual sabe amar a seu modo; o modo, pouco importa; o essencial é que saiba amar.",
            "Everyone knows how to love in their own way; the way matters little, the essential thing is knowing how to love.",
            "Machado de Assis",
        ),
        DailyQuote(
            "Liberdade é pouco. O que eu desejo ainda não tem nome.",
            "Freedom is not enough. What I desire still has no name.",
            "Clarice Lispector",
        ),
        DailyQuote(
            "Tudo vale a pena se a alma não é pequena.",
            "Everything is worthwhile if the soul is not small.",
            "Fernando Pessoa",
        ),
        DailyQuote(
            "Sempre imaginei que o paraíso fosse uma espécie de biblioteca.",
            "I have always imagined that Paradise will be a kind of library.",
            "Jorge Luis Borges",
        ),
        DailyQuote(
            "A vida não é a que a gente viveu, e sim a que a gente recorda, e como recorda para contá-la.",
            "Life is not what one lived, but what one remembers and how one remembers it in order to recount it.",
            "Gabriel García Márquez",
        ),
        DailyQuote(
            "Só se vê bem com o coração; o essencial é invisível aos olhos.",
            "One sees clearly only with the heart; what is essential is invisible to the eye.",
            "Antoine de Saint-Exupéry",
        ),
        DailyQuote(
            "A música expressa aquilo que não pode ser dito e sobre o qual é impossível permanecer em silêncio.",
            "Music expresses that which cannot be said and on which it is impossible to be silent.",
            "Victor Hugo",
        ),
        DailyQuote(
            "A beleza salvará o mundo.",
            "Beauty will save the world.",
            "Fiódor Dostoiévski",
        ),
        DailyQuote(
            "Os dois guerreiros mais poderosos são a paciência e o tempo.",
            "The two most powerful warriors are patience and time.",
            "Liev Tolstói",
        ),
        DailyQuote(
            "Um livro deve ser o machado para o mar congelado dentro de nós.",
            "A book must be the axe for the frozen sea within us.",
            "Franz Kafka",
        ),
        DailyQuote(
            "Seja você mesmo; todos os outros já foram escolhidos.",
            "Be yourself; everyone else is already taken.",
            "Oscar Wilde",
        ),
        DailyQuote(
            "O segredo de progredir é começar.",
            "The secret of getting ahead is getting started.",
            "Mark Twain",
        ),
        DailyQuote(
            "O mundo quebra a todos, e depois muitos ficam fortes nos lugares quebrados.",
            "The world breaks everyone, and afterward, many are strong at the broken places.",
            "Ernest Hemingway",
        ),
        DailyQuote(
            "Em tempos de engano universal, dizer a verdade é um ato revolucionário.",
            "In a time of deceit, telling the truth is a revolutionary act.",
            "George Orwell",
        ),
        DailyQuote(
            "Nem todos os que vagueiam estão perdidos.",
            "Not all those who wander are lost.",
            "J.R.R. Tolkien",
        ),
        DailyQuote(
            "Você nunca é velho demais para traçar outro objetivo ou sonhar um novo sonho.",
            "You are never too old to set another goal or to dream a new dream.",
            "C.S. Lewis",
        ),
        DailyQuote(
            "É bom ter um fim para a jornada; mas é a jornada que importa, no final.",
            "It is good to have an end to journey toward; but it is the journey that matters, in the end.",
            "Ursula K. Le Guin",
        ),
        DailyQuote(
            "Você não precisa queimar livros para destruir uma cultura. Basta fazer as pessoas pararem de lê-los.",
            "You don't have to burn books to destroy a culture. Just get people to stop reading them.",
            "Ray Bradbury",
        ),
        DailyQuote(
            "Livros são uma magia portátil única.",
            "Books are a uniquely portable magic.",
            "Stephen King",
        ),
        DailyQuote(
            "Contos de fadas são mais do que verdadeiros: eles nos dizem que dragões podem ser vencidos.",
            "Fairy tales are more than true: they tell us that dragons can be beaten.",
            "Neil Gaiman",
        ),
        DailyQuote(
            "A dor é inevitável. O sofrimento é opcional.",
            "Pain is inevitable. Suffering is optional.",
            "Haruki Murakami",
        ),
        DailyQuote(
            "Não há barreira, fechadura ou ferrolho que você possa impor à liberdade da minha mente.",
            "There is no gate, no lock, no bolt that you can set upon the freedom of my mind.",
            "Virginia Woolf",
        ),
        DailyQuote(
            "Não há prazer comparável ao da leitura.",
            "I declare after all there is no enjoyment like reading.",
            "Jane Austen",
        ),
        DailyQuote(
            "O começo é sempre hoje.",
            "The beginning is always today.",
            "Mary Shelley",
        ),
        DailyQuote(
            "Nenhum homem é inútil neste mundo enquanto aliviar o fardo de outro.",
            "No one is useless in this world who lightens the burdens of another.",
            "Charles Dickens",
        ),
        DailyQuote(
            "Sabemos o que somos, mas não sabemos o que poderemos ser.",
            "We know what we are, but know not what we may be.",
            "William Shakespeare",
        ),
        DailyQuote(
            "Tudo o que você puder fazer ou sonhar fazer, comece. A ousadia tem gênio, poder e magia.",
            "Whatever you can do or dream you can, begin it. Boldness has genius, power, and magic in it.",
            "Johann Wolfgang von Goethe",
        ),
        DailyQuote(
            "Sem música, a vida seria um erro.",
            "Without music, life would be a mistake.",
            "Friedrich Nietzsche",
        ),
        DailyQuote(
            "Não é porque as coisas são difíceis que não ousamos; é porque não ousamos que elas são difíceis.",
            "It is not because things are difficult that we do not dare; it is because we do not dare that they are difficult.",
            "Sêneca",
        ),
        DailyQuote(
            "A felicidade da sua vida depende da qualidade dos seus pensamentos.",
            "The happiness of your life depends upon the quality of your thoughts.",
            "Marco Aurélio",
        ),
        DailyQuote(
            "Somos o que fazemos repetidamente. A excelência, portanto, não é um ato, mas um hábito.",
            "We are what we repeatedly do. Excellence, then, is not an act, but a habit.",
            "Aristóteles",
        ),
        DailyQuote(
            "A sabedoria começa na admiração.",
            "Wisdom begins in wonder.",
            "Sócrates",
        ),
        DailyQuote(
            "No meio do inverno, descobri enfim que havia em mim um verão invencível.",
            "In the midst of winter, I found there was, within me, an invincible summer.",
            "Albert Camus",
        ),
        DailyQuote(
            "O que importa não é o que fizeram de nós, mas o que fazemos com o que fizeram de nós.",
            "Freedom is what you do with what's been done to you.",
            "Jean-Paul Sartre",
        ),
        DailyQuote(
            "A possibilidade de realizar um sonho é o que torna a vida interessante.",
            "It's the possibility of having a dream come true that makes life interesting.",
            "Paulo Coelho",
        ),
        DailyQuote(
            "O segredo não é correr atrás das borboletas; é cuidar do jardim para que elas venham até você.",
            "The secret is not to chase butterflies; it is to tend the garden so they come to you.",
            "Mário Quintana",
        ),
        DailyQuote(
            "Feliz aquele que transfere o que sabe e aprende o que ensina.",
            "Happy is the one who shares what they know and learns from what they teach.",
            "Cora Coralina",
        ),
        DailyQuote(
            "O correr da vida embrulha tudo; o que ela quer da gente é coragem.",
            "The rush of life wraps everything up; what life asks of us is courage.",
            "Guimarães Rosa",
        ),
        DailyQuote(
            "A vida só é possível reinventada.",
            "Life is only possible when reinvented.",
            "Cecília Meireles",
        ),
        DailyQuote(
            "No meio do caminho tinha uma pedra.",
            "In the middle of the road there was a stone.",
            "Carlos Drummond de Andrade",
        ),

        // === GAMES (32) ===
        DailyQuote(
            "Uma boa ideia é algo que não resolve apenas um problema, mas vários ao mesmo tempo.",
            "A good idea is something that does not solve just one single problem, but rather solves multiple problems at once.",
            "Shigeru Miyamoto",
        ),
        DailyQuote(
            "No meu cartão de visitas, sou presidente. Na minha mente, sou desenvolvedor. Mas no meu coração, sou um gamer.",
            "On my business card, I am a corporate president. In my mind, I am a game developer. But in my heart, I am a gamer.",
            "Satoru Iwata",
        ),
        DailyQuote(
            "Jogos são uma arte que nos permite viver experiências que seriam impossíveis na realidade.",
            "Video games are an art form that lets us experience things impossible in reality.",
            "Hideo Kojima",
        ),
        DailyQuote(
            "Superar desafios difíceis traz uma sensação de conquista que nada mais substitui.",
            "Overcoming hardship brings a sense of accomplishment that nothing else can replace.",
            "Hidetaka Miyazaki",
        ),
        DailyQuote(
            "A essência de um grande jogo está no risco e na recompensa.",
            "The essence of a great game lies in risk and reward.",
            "Masahiro Sakurai",
        ),
        DailyQuote(
            "Quando você quebra as convenções, abre portas para experiências totalmente novas.",
            "When you rethink conventions, you open the door to completely new experiences.",
            "Eiji Aonuma",
        ),
        DailyQuote(
            "Uma melodia memorável fica com o jogador muito depois de o console ser desligado.",
            "A memorable melody stays with the player long after the console is turned off.",
            "Nobuo Uematsu",
        ),
        DailyQuote(
            "A música de um jogo deve fazer você querer jogar ainda mais.",
            "Game music should make you want to keep playing.",
            "Koji Kondo",
        ),
        DailyQuote(
            "A pirataria é quase sempre um problema de serviço, e não de preço.",
            "Piracy is almost always a service problem and not a pricing problem.",
            "Gabe Newell",
        ),
        DailyQuote(
            "Foco é questão de decidir quais coisas você NÃO vai fazer.",
            "Focus is a matter of deciding what things you're not going to do.",
            "John Carmack",
        ),
        DailyQuote(
            "Um jogo é uma série de escolhas interessantes.",
            "A game is a series of interesting choices.",
            "Sid Meier",
        ),
        DailyQuote(
            "Os jogos são o único meio que permite experimentar a culpa e o triunfo através das próprias escolhas.",
            "Games are the only medium that lets you experience triumph through your own choices.",
            "Will Wright",
        ),
        DailyQuote(
            "Design por subtração: remova tudo o que não é essencial até restar apenas a emoção.",
            "Design by subtraction: remove everything non-essential until only emotion remains.",
            "Fumito Ueda",
        ),
        DailyQuote(
            "Os jogos não precisam apenas divertir; eles podem fazer você sentir algo inesquecível.",
            "Games don't just have to be fun; they can make you feel something unforgettable.",
            "Yoko Taro",
        ),
        DailyQuote(
            "Se o que você quer criar ainda não existe, construa você mesmo.",
            "If what you want to create doesn't exist yet, build it yourself.",
            "Yu Suzuki",
        ),
        DailyQuote(
            "A tensão nasce do equilíbrio entre o medo e a esperança de sobreviver.",
            "Tension is born from the balance between fear and the hope of surviving.",
            "Shinji Mikami",
        ),
        DailyQuote(
            "Grandes jogos são jogados, não apenas feitos.",
            "Great games are played, not just made.",
            "Todd Howard",
        ),
        DailyQuote(
            "Um homem escolhe; um escravo obedece.",
            "A man chooses; a slave obeys.",
            "Ken Levine",
        ),
        DailyQuote(
            "A melhor narrativa nos jogos acontece quando jogabilidade e história falam a mesma língua.",
            "The best storytelling in games happens when gameplay and narrative speak the same language.",
            "Amy Hennig",
        ),
        DailyQuote(
            "Boas histórias são sobre pessoas tentando fazer o melhor em um mundo imperfeito.",
            "Good stories are about people trying their best in an imperfect world.",
            "Neil Druckmann",
        ),
        DailyQuote(
            "Não lamente; seja melhor.",
            "Don't be sorry; be better.",
            "Cory Barlog",
        ),
        DailyQuote(
            "Escrever é acender uma lanterna no escuro sem saber exatamente o que ela vai revelar.",
            "Writing is shining a flashlight into the dark without knowing everything it will reveal.",
            "Sam Lake",
        ),
        DailyQuote(
            "A busca pela perfeição nunca termina, e é isso que a torna fascinante.",
            "The pursuit of perfection never ends, and that is what makes it fascinating.",
            "Kazunori Yamauchi",
        ),
        DailyQuote(
            "Apesar de tudo, ainda é você.",
            "Despite everything, it's still you.",
            "Toby Fox",
        ),
        DailyQuote(
            "Se você realmente ama o que está construindo, continue um passo por dia até ficar pronto.",
            "If you truly love what you're building, keep going one step a day until it's ready.",
            "Eric Barone",
        ),
        DailyQuote(
            "A criatividade floresce quando você dá ferramentas simples e liberdade total.",
            "Creativity flourishes when you give people simple tools and total freedom.",
            "Markus Persson",
        ),
        DailyQuote(
            "A paixão da comunidade é o combustível que mantém um jogo vivo por décadas.",
            "The passion of the community is the fuel that keeps a game alive for decades.",
            "Ed Boon",
        ),
        DailyQuote(
            "Ouvir os jogadores sem perder a própria visão é a chave para evoluir.",
            "Listening to players without losing your own vision is the key to evolving.",
            "Katsuhiro Harada",
        ),
        DailyQuote(
            "Comece pequeno, termine o que começou e aprenda com cada projeto.",
            "Start small, finish what you start, and learn from every project.",
            "John Romero",
        ),
        DailyQuote(
            "Todos os bons jogos devem ser fáceis de aprender e difíceis de dominar.",
            "All the best games are easy to learn and difficult to master.",
            "Nolan Bushnell",
        ),
        DailyQuote(
            "Se não é divertido, por que se dar ao trabalho?",
            "If it's not fun, why bother?",
            "Reggie Fils-Aimé",
        ),
        DailyQuote(
            "Quando todos jogam, todos vencem.",
            "When everybody plays, we all win.",
            "Phil Spencer",
        ),

        // === TECNOLOGIA & CIÊNCIA (39) ===
        DailyQuote(
            "Às vezes são as pessoas de quem ninguém espera nada que fazem as coisas que ninguém consegue imaginar.",
            "Sometimes it is the people no one can imagine anything of who do the things no one can imagine.",
            "Alan Turing",
        ),
        DailyQuote(
            "A imaginação é a faculdade descobridora, por excelência.",
            "Imagination is the Discovering Faculty, pre-eminently.",
            "Ada Lovelace",
        ),
        DailyQuote(
            "A frase mais perigosa da língua é: 'Sempre fizemos assim'.",
            "The most dangerous phrase in the language is, 'We've always done it this way.'",
            "Grace Hopper",
        ),
        DailyQuote(
            "A única forma de aprender uma nova linguagem é escrevendo programas nela.",
            "The only way to learn a new programming language is by writing programs in it.",
            "Dennis Ritchie",
        ),
        DailyQuote(
            "Na dúvida, use força bruta — mas só depois de pensar com clareza.",
            "When in doubt, use brute force.",
            "Ken Thompson",
        ),
        DailyQuote(
            "Falar é fácil. Mostre-me o código.",
            "Talk is cheap. Show me the code.",
            "Linus Torvalds",
        ),
        DailyQuote(
            "A Web é para todos.",
            "This is for everyone.",
            "Tim Berners-Lee",
        ),
        DailyQuote(
            "Compartilhar conhecimento é o ato mais fundamental da amizade.",
            "Sharing knowledge is the most fundamental act of friendship.",
            "Richard Stallman",
        ),
        DailyQuote(
            "A otimização prematura é a raiz de todo o mal — meça antes de otimizar.",
            "Premature optimization is the root of all evil.",
            "Donald Knuth",
        ),
        DailyQuote(
            "A simplicidade é pré-requisito para a confiabilidade.",
            "Simplicity is prerequisite for reliability.",
            "Edsger W. Dijkstra",
        ),
        DailyQuote(
            "Existem apenas dois tipos de linguagens: aquelas de que as pessoas reclamam e aquelas que ninguém usa.",
            "There are only two kinds of languages: the ones people complain about and the ones nobody uses.",
            "Bjarne Stroustrup",
        ),
        DailyQuote(
            "O código é lido com muito mais frequência do que é escrito.",
            "Code is read much more often than it is written.",
            "Guido van Rossum",
        ),
        DailyQuote(
            "Depurar é duas vezes mais difícil do que escrever o código pela primeira vez.",
            "Debugging is twice as hard as writing the code in the first place.",
            "Brian Kernighan",
        ),
        DailyQuote(
            "Se as pessoas não acreditam que a matemática é simples, é apenas porque não percebem o quão complicada é a vida.",
            "If people do not believe that mathematics is simple, it is only because they do not realize how complicated life is.",
            "John von Neumann",
        ),
        DailyQuote(
            "A informação é a resolução da incerteza.",
            "Information is the resolution of uncertainty.",
            "Claude Shannon",
        ),
        DailyQuote(
            "A melhor maneira de prever o futuro é inventá-lo.",
            "The best way to predict the future is to invent it.",
            "Alan Kay",
        ),
        DailyQuote(
            "Continue com fome. Continue bobo.",
            "Stay hungry. Stay foolish.",
            "Steve Jobs",
        ),
        DailyQuote(
            "Nunca confie em um computador que você não consegue jogar pela janela.",
            "Never trust a computer you can't throw out a window.",
            "Steve Wozniak",
        ),
        DailyQuote(
            "A maioria das pessoas superestima o que pode fazer em um ano e subestima o que pode fazer em dez.",
            "Most people overestimate what they can do in one year and underestimate what they can do in ten years.",
            "Bill Gates",
        ),
        DailyQuote(
            "Não seja o sabe-tudo; seja o aprende-tudo.",
            "Don't be a know-it-all; be a learn-it-all.",
            "Satya Nadella",
        ),
        DailyQuote(
            "Use seu fracasso como um emblema de honra.",
            "Wear your failure as a badge of honor.",
            "Sundar Pichai",
        ),
        DailyQuote(
            "A resiliência importa mais do que a inteligência.",
            "Resilience matters more than intelligence.",
            "Jensen Huang",
        ),
        DailyQuote(
            "Corra na direção dos problemas mais difíceis; é lá que você mais cresce.",
            "Run toward the hardest problems; that's where you grow the most.",
            "Lisa Su",
        ),
        DailyQuote(
            "O presente é deles; o futuro, pelo qual realmente trabalhei, é meu.",
            "The present is theirs; the future, for which I really worked, is mine.",
            "Nikola Tesla",
        ),
        DailyQuote(
            "A imaginação é mais importante do que o conhecimento.",
            "Imagination is more important than knowledge.",
            "Albert Einstein",
        ),
        DailyQuote(
            "O primeiro princípio é que você não deve enganar a si mesmo — e você é a pessoa mais fácil de enganar.",
            "The first principle is that you must not fool yourself — and you are the easiest person to fool.",
            "Richard Feynman",
        ),
        DailyQuote(
            "Em algum lugar, algo incrível está esperando para ser descoberto.",
            "Somewhere, something incredible is waiting to be known.",
            "Carl Sagan",
        ),
        DailyQuote(
            "Lembre-se de olhar para as estrelas e não para os seus pés.",
            "Remember to look up at the stars and not down at your feet.",
            "Stephen Hawking",
        ),
        DailyQuote(
            "Nada na vida deve ser temido, apenas compreendido.",
            "Nothing in life is to be feared, it is only to be understood.",
            "Marie Curie",
        ),
        DailyQuote(
            "Se enxerguei mais longe, foi por estar sobre ombros de gigantes.",
            "If I have seen further, it is by standing on the shoulders of giants.",
            "Isaac Newton",
        ),
        DailyQuote(
            "A simplicidade é o último grau de sofisticação.",
            "Simplicity is the ultimate sophistication.",
            "Leonardo da Vinci",
        ),
        DailyQuote(
            "Eu não falhei. Apenas descobri dez mil maneiras que não funcionam.",
            "I have not failed. I've just found 10,000 ways that won't work.",
            "Thomas Edison",
        ),
        DailyQuote(
            "Tanto se você acha que pode quanto se acha que não pode, você está certo.",
            "Whether you think you can, or you think you can't — you're right.",
            "Henry Ford",
        ),
        DailyQuote(
            "É sempre o Dia 1.",
            "It is always Day 1.",
            "Jeff Bezos",
        ),
        DailyQuote(
            "Faça algo que as pessoas realmente queiram.",
            "Make something people want.",
            "Paul Graham",
        ),
        DailyQuote(
            "O software está devorando o mundo.",
            "Software is eating the world.",
            "Marc Andreessen",
        ),
        DailyQuote(
            "A verdadeira simplicidade é muito mais do que a ausência de desordem; é trazer ordem à complexidade.",
            "True simplicity is so much more than just the absence of clutter; it's about bringing order to complexity.",
            "Jony Ive",
        ),
        DailyQuote(
            "Bom design é o mínimo de design possível.",
            "Good design is as little design as possible.",
            "Dieter Rams",
        ),
        DailyQuote(
            "Bom design é realmente muito mais difícil de notar do que mau design, porque se encaixa tão bem nas nossas necessidades que se torna invisível.",
            "Good design is actually a lot harder to notice than poor design, in part because good designs fit our needs so well that the design is invisible.",
            "Don Norman",
        ),
    )

    private fun gcd(a: Int, b: Int): Int {
        var x = a
        var y = b
        while (y != 0) {
            val t = x % y
            x = y
            y = t
        }
        return x
    }

    private val dailyStep: Int by lazy {
        val size = all.size
        var step = 37
        while (step < size && gcd(step, size) != 1) {
            step++
        }
        step
    }

    fun quoteOfTheDay(epochDay: Long = LocalDate.now().toEpochDay()): DailyQuote {
        val size = all.size.toLong()
        val raw = (epochDay * dailyStep) % size
        val index = ((raw + size) % size).toInt()
        return all[index]
    }
}
