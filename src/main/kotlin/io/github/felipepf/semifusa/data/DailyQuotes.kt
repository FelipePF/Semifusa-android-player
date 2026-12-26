package io.github.felipepf.semifusa.data

import androidx.compose.runtime.Immutable
import java.time.LocalDate
import java.time.LocalTime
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
        // === MÚSICA & ÁUDIO (85) ===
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
        DailyQuote(
            "Sem música, a vida seria uma jornada através de um deserto.",
            "Without music, life would be a journey through a desert.",
            "Pat Conroy",
        ),
        DailyQuote(
            "A música lava da alma a poeira da vida cotidiana.",
            "Music washes away from the soul the dust of everyday life.",
            "Berthold Auerbach",
        ),
        DailyQuote(
            "Onde as palavras falham, a música fala.",
            "Where words fail, music speaks.",
            "Hans Christian Andersen",
        ),
        DailyQuote(
            "A música é o vinho que enche o cálice do silêncio.",
            "Music is the wine that fills the cup of silence.",
            "Robert Fripp",
        ),
        DailyQuote(
            "A música é a arte mais direta; ela entra pelo ouvido e vai direto ao coração.",
            "Music is the most direct art; it enters through the ear and goes straight to the heart.",
            "Magdalena Martínez",
        ),
        DailyQuote(
            "A música é o verdadeiro idioma universal da humanidade.",
            "Music is the universal language of mankind.",
            "Henry Wadsworth Longfellow",
        ),
        DailyQuote(
            "A música dá alma ao universo, asas à mente, voo à imaginação e vida a tudo.",
            "Music gives a soul to the universe, wings to the mind, flight to the imagination and life to everything.",
            "Platão",
        ),
        DailyQuote(
            "Eu não faço música para os olhos. Eu faço música para os ouvidos.",
            "I don't make music for eyes. I make music for ears.",
            "Adele",
        ),
        DailyQuote(
            "Você não precisa de um meteorologista para saber de que lado o vento sopra.",
            "You don't need a weatherman to know which way the wind blows.",
            "Bob Dylan",
        ),
        DailyQuote(
            "As pessoas não têm ideia do quanto o silêncio é importante na música.",
            "People have no idea how important silence is in music.",
            "Keith Jarrett",
        ),
        DailyQuote(
            "Tocar uma nota errada é insignificante; tocar sem paixão é imperdoável.",
            "To play a wrong note is insignificant; to play without passion is inexcusable.",
            "Ludwig van Beethoven",
        ),
        DailyQuote(
            "A música é o prazer que a mente humana experimenta ao contar sem saber que está contando.",
            "Music is the pleasure the human mind experiences from counting without being aware that it is counting.",
            "Gottfried Wilhelm Leibniz",
        ),
        DailyQuote(
            "A música é arquitetura líquida; a arquitetura é música congelada.",
            "Music is liquid architecture; architecture is frozen music.",
            "Johann Wolfgang von Goethe",
        ),
        DailyQuote(
            "Jazz não está morto, ele apenas tem um cheiro engraçado.",
            "Jazz is not dead, it just smells funny.",
            "Frank Zappa",
        ),
        DailyQuote(
            "A música é minha religião.",
            "Music is my religion.",
            "Jimi Hendrix",
        ),
        DailyQuote(
            "Se eu não fosse físico, provavelmente seria músico.",
            "If I were not a physicist, I would probably be a musician.",
            "Albert Einstein",
        ),
        DailyQuote(
            "O ritmo está em tudo o que vive.",
            "Rhythm is in everything that lives.",
            "Buddy Rich",
        ),
        DailyQuote(
            "A música é a única coisa que faz sentido quando tudo o mais desmorona.",
            "Music is the only thing that makes sense anymore.",
            "Charles Bukowski",
        ),
        DailyQuote(
            "Não existem duas palavras mais prejudiciais na língua do que 'bom trabalho'.",
            "There are no two words in the English language more harmful than 'good job'.",
            "Damien Chazelle",
        ),
        DailyQuote(
            "A música é o som do que não pode ser dito em palavras.",
            "Music is the sound of what cannot be said in words.",
            "Aldous Huxley",
        ),
        DailyQuote(
            "A coisa mais difícil na música é manter a simplicidade.",
            "The hardest thing in music is to keep it simple.",
            "B.B. King",
        ),
        DailyQuote(
            "Um pintor pinta imagens em tela. Mas os músicos pintam suas imagens no silêncio.",
            "A painter paints pictures on canvas. But musicians paint their pictures on silence.",
            "Leopold Stokowski",
        ),
        DailyQuote(
            "A música é a forma mais forte de magia.",
            "Music is the strongest form of magic.",
            "Marilyn Manson",
        ),
        DailyQuote(
            "A música deve fazer brotar fogo do coração do homem e lágrimas dos olhos da mulher.",
            "Music should strike fire from the heart of man, and bring tears from the eyes of woman.",
            "Ludwig van Beethoven",
        ),
        DailyQuote(
            "Não toque o que está lá; toque o que não está lá.",
            "Don't play what's there, play what's not there.",
            "Miles Davis",
        ),
        DailyQuote(
            "O silêncio é a tela sobre a qual a música é pintada.",
            "Silence is the canvas upon which music is painted.",
            "John Cage",
        ),
        DailyQuote(
            "Tudo o que fazemos é música.",
            "Everything we do is music.",
            "John Cage",
        ),
        DailyQuote(
            "A música é uma lei moral. Ela dá tom ao universo.",
            "Music is a moral law. It gives soul to the universe.",
            "Platão",
        ),
        DailyQuote(
            "Eu canto porque sou feliz, eu canto porque sou livre.",
            "I sing because I'm happy, I sing because I'm free.",
            "Mahalia Jackson",
        ),
        DailyQuote(
            "O estúdio é um instrumento musical.",
            "The studio is a musical instrument.",
            "Brian Eno",
        ),
        DailyQuote(
            "Tudo o que você precisa é de uma grande canção e de uma interpretação honesta.",
            "All you need is a great song and an honest performance.",
            "George Martin",
        ),
        DailyQuote(
            "Não se trata de quantas notas você toca, mas do sentimento por trás delas.",
            "It's not about how many notes you play, it's about the feeling behind them.",
            "David Gilmour",
        ),
        DailyQuote(
            "A música pode nomear o inominável e comunicar o incognoscível.",
            "Music can name the unnameable and communicate the unknowable.",
            "Leonard Bernstein",
        ),
        DailyQuote(
            "Se você tiver que perguntar o que é jazz, nunca vai saber.",
            "If you have to ask what jazz is, you'll never know.",
            "Louis Armstrong",
        ),
        DailyQuote(
            "O blues teve um filho e eles o chamaram de rock and roll.",
            "The blues had a baby and they named it rock and roll.",
            "Muddy Waters",
        ),
        DailyQuote(
            "Eu nunca pratico meu violão; eu apenas toco.",
            "I never practice my guitar — from time to time I just open the case and throw in a piece of raw meat.",
            "Wes Montgomery",
        ),
        DailyQuote(
            "A vida parece continuar sem esforço quando estou cheio de música.",
            "Life seems to go on without effort when I am filled with music.",
            "George Eliot",
        ),
        DailyQuote(
            "A música é a literatura do coração; ela começa onde termina a fala.",
            "Music is the literature of the heart; it commences where speech ends.",
            "Alphonse de Lamartine",
        ),
        DailyQuote(
            "A música é a poesia do ar.",
            "Music is the poetry of the air.",
            "Jean Paul",
        ),
        DailyQuote(
            "O que seria da vida sem a coragem de tentar algo novo?",
            "What would life be if we had no courage to attempt anything?",
            "Vincent van Gogh",
        ),

        // === LIVROS & LITERATURA (78) ===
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
        DailyQuote(
            "Um leitor vive mil vidas antes de morrer. O homem que nunca lê vive apenas uma.",
            "A reader lives a thousand lives before he dies. The man who never reads lives only one.",
            "George R.R. Martin",
        ),
        DailyQuote(
            "Um quarto sem livros é como um corpo sem alma.",
            "A room without books is like a body without a soul.",
            "Marco Túlio Cícero",
        ),
        DailyQuote(
            "Não há amigo tão leal quanto um livro.",
            "There is no friend as loyal as a book.",
            "Ernest Hemingway",
        ),
        DailyQuote(
            "Os livros são os espelhos da alma.",
            "Books are the mirrors of the soul.",
            "Virginia Woolf",
        ),
        DailyQuote(
            "Ler é viajar sem sair do lugar.",
            "Reading is a discount ticket to everywhere.",
            "Mary Schmich",
        ),
        DailyQuote(
            "Escrever é uma forma de terapia; às vezes me pergunto como todos aqueles que não escrevem conseguem escapar da loucura.",
            "Writing is a form of therapy; sometimes I wonder how all those who do not write manage to escape the madness.",
            "Graham Greene",
        ),
        DailyQuote(
            "Os limites da minha linguagem são os limites do meu mundo.",
            "The limits of my language mean the limits of my world.",
            "Ludwig Wittgenstein",
        ),
        DailyQuote(
            "Penso, logo existo.",
            "I think, therefore I am.",
            "René Descartes",
        ),
        DailyQuote(
            "Conhece-te a ti mesmo.",
            "Know thyself.",
            "Sócrates",
        ),
        DailyQuote(
            "A vida não examinada não vale a pena ser vivida.",
            "The unexamined life is not worth living.",
            "Sócrates",
        ),
        DailyQuote(
            "Quem tem um porquê para viver pode suportar quase qualquer como.",
            "He who has a why to live can bear almost any how.",
            "Friedrich Nietzsche",
        ),
        DailyQuote(
            "A sorte favorece a mente preparada.",
            "Fortune favors the prepared mind.",
            "Louis Pasteur",
        ),
        DailyQuote(
            "Não podemos banhar-nos duas vezes no mesmo rio.",
            "No man ever steps in the same river twice.",
            "Heráclito",
        ),
        DailyQuote(
            "A paciência é amarga, mas seu fruto é doce.",
            "Patience is bitter, but its fruit is sweet.",
            "Jean-Jacques Rousseau",
        ),
        DailyQuote(
            "A medida do amor é amar sem medida.",
            "The measure of love is to love without measure.",
            "Santo Agostinho",
        ),
        DailyQuote(
            "Não é o que acontece com você, mas como você reage a isso que importa.",
            "It's not what happens to you, but how you react to it that matters.",
            "Epicteto",
        ),
        DailyQuote(
            "Enquanto esperamos pela vida, a vida passa.",
            "While we wait for life, life passes.",
            "Sêneca",
        ),
        DailyQuote(
            "O obstáculo no caminho torna-se o caminho.",
            "The obstacle in the path becomes the path.",
            "Marco Aurélio",
        ),
        DailyQuote(
            "Não perca mais tempo discutindo o que um bom homem deve ser. Seja um.",
            "Waste no more time arguing about what a good man should be. Be one.",
            "Marco Aurélio",
        ),
        DailyQuote(
            "A dúvida é o princípio da sabedoria.",
            "Doubt is the origin of wisdom.",
            "René Descartes",
        ),
        DailyQuote(
            "O homem é condenado a ser livre.",
            "Man is condemned to be free.",
            "Jean-Paul Sartre",
        ),
        DailyQuote(
            "A leitura faz o homem completo; a conversa o torna ágil; e a escrita o torna preciso.",
            "Reading maketh a full man; conference a ready man; and writing an exact man.",
            "Francis Bacon",
        ),
        DailyQuote(
            "Saber muito não lhe torna inteligente. A inteligência se traduz na forma que você recolhe, julga, maneja e, sobretudo, onde e como aplica esta informação.",
            "It is not enough to have a good mind; the main thing is to use it well.",
            "René Descartes",
        ),
        DailyQuote(
            "Todas as famílias felizes se parecem; cada família infeliz é infeliz à sua maneira.",
            "All happy families are alike; each unhappy family is unhappy in its own way.",
            "Liev Tolstói",
        ),
        DailyQuote(
            "Chama-me Ismael.",
            "Call me Ishmael.",
            "Herman Melville",
        ),
        DailyQuote(
            "Era o melhor dos tempos, era o pior dos tempos.",
            "It was the best of times, it was the worst of times.",
            "Charles Dickens",
        ),
        DailyQuote(
            "Não há nada nobre em ser superior ao seu semelhante; a verdadeira nobreza está em ser superior ao seu antigo eu.",
            "There is nothing noble in being superior to your fellow man; true nobility is being superior to your former self.",
            "Ernest Hemingway",
        ),
        DailyQuote(
            "Se você quer saber como um homem é, veja como ele trata seus inferiores, não seus iguais.",
            "If you want to know what a man's like, take a good look at how he treats his inferiors, not his equals.",
            "J.K. Rowling",
        ),
        DailyQuote(
            "O medo mata a mente.",
            "I must not fear. Fear is the mind-killer.",
            "Frank Herbert",
        ),
        DailyQuote(
            "A violência é o último refúgio do incompetente.",
            "Violence is the last refuge of the incompetent.",
            "Isaac Asimov",
        ),
        DailyQuote(
            "Qualquer tecnologia suficientemente avançada é indistinguível de magia.",
            "Any sufficiently advanced technology is indistinguishable from magic.",
            "Arthur C. Clarke",
        ),
        DailyQuote(
            "A única maneira de descobrir os limites do possível é aventurar-se um pouco além deles, no impossível.",
            "The only way of discovering the limits of the possible is to venture a little way past them into the impossible.",
            "Arthur C. Clarke",
        ),
        DailyQuote(
            "Não entre em pânico.",
            "Don't Panic.",
            "Douglas Adams",
        ),
        DailyQuote(
            "O tempo é uma ilusão. A hora do almoço, duplamente.",
            "Time is an illusion. Lunchtime doubly so.",
            "Douglas Adams",
        ),
        DailyQuote(
            "Viver é a coisa mais rara do mundo. A maioria das pessoas apenas existe.",
            "To live is the rarest thing in the world. Most people exist, that is all.",
            "Oscar Wilde",
        ),
        DailyQuote(
            "Estamos todos na sarjeta, mas alguns de nós estão olhando para as estrelas.",
            "We are all in the gutter, but some of us are looking at the stars.",
            "Oscar Wilde",
        ),
        DailyQuote(
            "A verdadeira viagem de descobrimento não consiste em procurar novas paisagens, mas em ter novos olhos.",
            "The real voyage of discovery consists not in seeking new landscapes, but in having new eyes.",
            "Marcel Proust",
        ),
        DailyQuote(
            "Cada criança é um artista. O problema é como permanecer artista depois de crescer.",
            "Every child is an artist. The problem is how to remain an artist once we grow up.",
            "Pablo Picasso",
        ),

        // === GAMES (66) ===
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
        DailyQuote(
            "Um jogo adiado eventualmente fica bom, mas um jogo apressado é ruim para sempre.",
            "A delayed game is eventually good, but a rushed game is forever bad.",
            "Shigeru Miyamoto",
        ),
        DailyQuote(
            "O homem certo no lugar errado pode fazer toda a diferença no mundo.",
            "The right man in the wrong place can make all the difference in the world.",
            "Marc Laidlaw (Half-Life 2)",
        ),
        DailyQuote(
            "O bolo é uma mentira.",
            "The cake is a lie.",
            "Erik Wolpaw (Portal)",
        ),
        DailyQuote(
            "A guerra. A guerra nunca muda.",
            "War. War never changes.",
            "Tim Cain (Fallout)",
        ),
        DailyQuote(
            "É perigoso ir sozinho! Leve isto.",
            "It's dangerous to go alone! Take this.",
            "Shigeru Miyamoto (The Legend of Zelda)",
        ),
        DailyQuote(
            "O que é melhor: nascer bom ou superar sua natureza maligna com grande esforço?",
            "What is better — to be born good, or to overcome your evil nature through great effort?",
            "Emil Pagliarulo (Skyrim)",
        ),
        DailyQuote(
            "Não tenha medo do escuro, meu amigo. E que o banquete comece.",
            "Fear not the dark, my friend, and let the feast begin.",
            "Hidetaka Miyazaki (Dark Souls III)",
        ),
        DailyQuote(
            "Louvado seja o Sol!",
            "Praise the Sun!",
            "Hidetaka Miyazaki (Dark Souls)",
        ),
        DailyQuote(
            "A esperança é o que nos torna fortes. É por isso que estamos aqui.",
            "Hope is what makes us strong. It is why we are here.",
            "Stig Asmussen (God of War III)",
        ),
        DailyQuote(
            "Permaneça determinado.",
            "Stay determined.",
            "Toby Fox (Undertale)",
        ),
        DailyQuote(
            "Nada é verdadeiro, tudo é permitido.",
            "Nothing is true, everything is permitted.",
            "Corey May (Assassin's Creed)",
        ),
        DailyQuote(
            "Você não precisa de um motivo para ajudar as pessoas.",
            "You don't need a reason to help people.",
            "Hiroyuki Ito (Final Fantasy IX)",
        ),
        DailyQuote(
            "Até nos momentos mais sombrios, não podemos desistir das coisas que nos tornam humanos.",
            "Even in dark times, we cannot relinquish the things that make us human.",
            "Dmitry Glukhovsky (Metro 2033)",
        ),
        DailyQuote(
            "Um herói não precisa falar. Quando ele se vai, o mundo falará por ele.",
            "A hero need not speak. When he is gone, the world will speak for him.",
            "Joseph Staten (Halo)",
        ),
        DailyQuote(
            "Mantenha suas expectativas baixas, garoto, e você nunca ficará desapontado.",
            "Keep your expectations low, boy, and you will never be disappointed.",
            "Cory Barlog (God of War)",
        ),
        DailyQuote(
            "O passado é um quebra-cabeça, como um espelho quebrado.",
            "The past is a puzzle, like a broken mirror.",
            "Sam Lake (Max Payne)",
        ),
        DailyQuote(
            "Você pode fazer isso.",
            "You can do this.",
            "Maddy Thorson (Celeste)",
        ),
        DailyQuote(
            "Respire fundo. Você consegue.",
            "Just breathe. Why are you so nervous?",
            "Maddy Thorson (Celeste)",
        ),
        DailyQuote(
            "Nenhuma mente para pensar. Nenhuma vontade para quebrar.",
            "No mind to think. No will to break.",
            "Ari Gibson & William Pellen (Hollow Knight)",
        ),
        DailyQuote(
            "O universo é, e nós somos.",
            "The universe is, and we are.",
            "Alex Beachum (Outer Wilds)",
        ),
        DailyQuote(
            "A ciência nos obriga a explodir o Sol.",
            "Science compels us to explode the sun!",
            "Alex Beachum (Outer Wilds)",
        ),
        DailyQuote(
            "Acorde, samurai. Temos uma cidade para queimar.",
            "Wake the f*** up, Samurai. We have a city to burn.",
            "CD Projekt Red (Cyberpunk 2077)",
        ),
        DailyQuote(
            "O mal é o mal. Menor, maior, médio — faz tudo igual.",
            "Evil is evil. Lesser, greater, middling — makes no difference.",
            "Andrzej Sapkowski (The Witcher)",
        ),
        DailyQuote(
            "Seja leal ao que importa.",
            "Be loyal to what matters.",
            "Dan Houser (Red Dead Redemption 2)",
        ),
        DailyQuote(
            "Nós somos fantasmas em um mundo que não nos quer mais.",
            "We're more ghosts than people.",
            "Dan Houser (Red Dead Redemption 2)",
        ),
        DailyQuote(
            "Não importa o quão escura seja a noite, a manhã sempre chega.",
            "No matter how dark the night, morning always comes.",
            "Kazushige Nojima (Final Fantasy X)",
        ),
        DailyQuote(
            "Os videogames são ruins para você? Foi o que disseram sobre o rock 'n' roll.",
            "Video games are bad for you? That's what they said about rock 'n' roll.",
            "Shigeru Miyamoto",
        ),
        DailyQuote(
            "A diversão é apenas outra palavra para aprendizado.",
            "Fun is just another word for learning.",
            "Raph Koster",
        ),
        DailyQuote(
            "Não paramos de jogar porque envelhecemos; envelhecemos porque paramos de jogar.",
            "We don't stop playing because we grow old; we grow old because we stop playing.",
            "George Bernard Shaw",
        ),
        DailyQuote(
            "A música nos jogos é o guia emocional do jogador.",
            "Music in games is the emotional guide for the player.",
            "Yoko Shimomura",
        ),
        DailyQuote(
            "Um designer sabe que alcançou a perfeição não quando não há mais nada a acrescentar, mas quando não há mais nada a retirar.",
            "A designer knows he has achieved perfection not when there is nothing left to add, but when there is nothing left to take away.",
            "Antoine de Saint-Exupéry",
        ),
        DailyQuote(
            "Falhar não significa que o jogo acabou, significa tentar novamente com experiência.",
            "Failure doesn't mean the game is over, it means try again with experience.",
            "Hidetaka Miyazaki",
        ),
        DailyQuote(
            "Não conte os dias; faça os dias contarem.",
            "Don't count the days, make the days count.",
            "Muhammad Ali",
        ),
        DailyQuote(
            "A tecnologia é a fogueira ao redor da qual contamos nossas histórias.",
            "Technology is the campfire around which we tell our stories.",
            "Laurie Anderson",
        ),

        // === TECNOLOGIA & CIÊNCIA (77) ===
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
        DailyQuote(
            "Se você não consegue explicar algo de forma simples, é porque não entendeu bem o suficiente.",
            "If you can't explain it simply, you don't understand it well enough.",
            "Albert Einstein",
        ),
        DailyQuote(
            "No meio da dificuldade encontra-se a oportunidade.",
            "In the middle of difficulty lies opportunity.",
            "Albert Einstein",
        ),
        DailyQuote(
            "A ciência não é apenas compatível com a espiritualidade; ela é uma fonte profunda de espiritualidade.",
            "Science is not only compatible with spirituality; it is a profound source of spirituality.",
            "Carl Sagan",
        ),
        DailyQuote(
            "Afirmações extraordinárias exigem evidências extraordinárias.",
            "Extraordinary claims require extraordinary evidence.",
            "Carl Sagan",
        ),
        DailyQuote(
            "Somos feitos de poeira de estrelas.",
            "We are made of star-stuff.",
            "Carl Sagan",
        ),
        DailyQuote(
            "A inteligência é a capacidade de se adaptar à mudança.",
            "Intelligence is the ability to adapt to change.",
            "Stephen Hawking",
        ),
        DailyQuote(
            "O maior inimigo do conhecimento não é a ignorância, é a ilusão do conhecimento.",
            "The greatest enemy of knowledge is not ignorance, it is the illusion of knowledge.",
            "Daniel J. Boorstin",
        ),
        DailyQuote(
            "O que não consigo criar, eu não entendo.",
            "What I cannot create, I do not understand.",
            "Richard Feynman",
        ),
        DailyQuote(
            "Prefiro ter perguntas que não podem ser respondidas do que respostas que não podem ser questionadas.",
            "I would rather have questions that can't be answered than answers that can't be questioned.",
            "Richard Feynman",
        ),
        DailyQuote(
            "A ciência é a crença na ignorância dos especialistas.",
            "Science is the belief in the ignorance of experts.",
            "Richard Feynman",
        ),
        DailyQuote(
            "Se você quiser encontrar os segredos do universo, pense em termos de energia, frequência e vibração.",
            "If you want to find the secrets of the universe, think in terms of energy, frequency and vibration.",
            "Nikola Tesla",
        ),
        DailyQuote(
            "A ciência nada mais é do que o refinamento do pensamento cotidiano.",
            "The whole of science is nothing more than a refinement of everyday thinking.",
            "Albert Einstein",
        ),
        DailyQuote(
            "A mente que se abre a uma nova ideia jamais voltará ao seu tamanho original.",
            "The mind that opens to a new idea never returns to its original size.",
            "Oliver Wendell Holmes",
        ),
        DailyQuote(
            "Seja menos curioso sobre pessoas e mais curioso sobre ideias.",
            "Be less curious about people and more curious about ideas.",
            "Marie Curie",
        ),
        DailyQuote(
            "Nunca se nota o que já foi feito; só se vê o que ainda falta fazer.",
            "One never notices what has been done; one can only see what remains to be done.",
            "Marie Curie",
        ),
        DailyQuote(
            "A matemática é a rainha das ciências.",
            "Mathematics is the queen of the sciences.",
            "Carl Friedrich Gauss",
        ),
        DailyQuote(
            "Os números governam o universo.",
            "Number rules the universe.",
            "Pitágoras",
        ),
        DailyQuote(
            "Dê-me um ponto de apoio e eu moverei o mundo.",
            "Give me a lever long enough and a fulcrum on which to place it, and I shall move the world.",
            "Arquimedes",
        ),
        DailyQuote(
            "E no entanto ela se move.",
            "And yet it moves.",
            "Galileu Galilei",
        ),
        DailyQuote(
            "Meça o que é mensurável e torne mensurável o que não o é.",
            "Measure what is measurable, and make measurable what is not so.",
            "Galileu Galilei",
        ),
        DailyQuote(
            "O bom código é sua própria melhor documentação.",
            "Good code is its own best documentation.",
            "Steve McConnell",
        ),
        DailyQuote(
            "Qualquer tolo pode escrever código que um computador entenda. Bons programadores escrevem código que humanos entendam.",
            "Any fool can write code that a computer can understand. Good programmers write code that humans can understand.",
            "Martin Fowler",
        ),
        DailyQuote(
            "Faça funcionar, faça certo, faça rápido.",
            "Make it work, make it right, make it fast.",
            "Kent Beck",
        ),
        DailyQuote(
            "Primeiro, resolva o problema. Depois, escreva o código.",
            "First, solve the problem. Then, write the code.",
            "John Johnson",
        ),
        DailyQuote(
            "A simplicidade é a alma da eficiência.",
            "Simplicity is the soul of efficiency.",
            "Austin Freeman",
        ),
        DailyQuote(
            "Programas devem ser escritos para pessoas lerem, e apenas incidentalmente para máquinas executarem.",
            "Programs must be written for people to read, and only incidentally for machines to execute.",
            "Harold Abelson",
        ),
        DailyQuote(
            "A ciência da computação não é mais sobre computadores do que a astronomia é sobre telescópios.",
            "Computer science is no more about computers than astronomy is about telescopes.",
            "Edsger W. Dijkstra",
        ),
        DailyQuote(
            "Testar mostra a presença de bugs, não a ausência deles.",
            "Program testing can be used to show the presence of bugs, but never to show their absence.",
            "Edsger W. Dijkstra",
        ),
        DailyQuote(
            "Design não é apenas o que parece e o que se sente. Design é como funciona.",
            "Design is not just what it looks like and feels like. Design is how it works.",
            "Steve Jobs",
        ),
        DailyQuote(
            "Inovação distingue um líder de um seguidor.",
            "Innovation distinguishes between a leader and a follower.",
            "Steve Jobs",
        ),
        DailyQuote(
            "A tecnologia é melhor quando aproxima as pessoas.",
            "Technology is best when it brings people together.",
            "Matt Mullenweg",
        ),
        DailyQuote(
            "O verdadeiro perigo não é que os computadores comecem a pensar como humanos, mas que os humanos comecem a pensar como computadores.",
            "The real danger is not that computers will begin to think like men, but that men will begin to think like computers.",
            "Sydney J. Harris",
        ),
        DailyQuote(
            "A melhor mensagem de erro é aquela que nunca aparece.",
            "The best error message is the one that never shows up.",
            "Thomas Fuchs",
        ),
        DailyQuote(
            "Um navio no porto está seguro, mas não é para isso que os navios são construídos.",
            "A ship in port is safe, but that is not what ships are built for.",
            "Grace Hopper",
        ),
        DailyQuote(
            "É mais fácil pedir perdão do que pedir permissão.",
            "It is easier to ask forgiveness than it is to get permission.",
            "Grace Hopper",
        ),
        DailyQuote(
            "Podemos ver apenas um pouco à frente, mas o suficiente para perceber que há muito a ser feito.",
            "We can only see a short distance ahead, but we can see plenty there that needs to be done.",
            "Alan Turing",
        ),
        DailyQuote(
            "Os cientistas estudam o mundo como ele é; os engenheiros criam o mundo que nunca existiu.",
            "Scientists study the world as it is; engineers create the world that has never been.",
            "Theodore von Kármán",
        ),
        DailyQuote(
            "A perfeição é alcançada não quando não há mais nada a acrescentar, mas quando não há mais nada a retirar.",
            "Perfection is achieved, not when there is nothing more to add, but when there is nothing left to take away.",
            "Antoine de Saint-Exupéry",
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

    /**
     * Coprime step near all.size / 4 so each 8-hour rotation automatically jumps
     * into a different theme block and visits every quote before repeating.
     */
    private val slotStep: Int by lazy {
        val size = all.size
        var step = (size / 4).coerceAtLeast(1) + 2
        while (step < size && gcd(step, size) != 1) {
            step++
        }
        step
    }

    /**
     * Rotates every 12 hours (00:00 and 12:00 local time): 2 distinct slots per day.
     */
    fun currentSlot(
        date: LocalDate = LocalDate.now(),
        time: LocalTime = LocalTime.now(),
    ): Long {
        return date.toEpochDay() * 2L + (time.hour / 12L)
    }

    fun quoteOfTheDay(slot: Long = currentSlot()): DailyQuote {
        val size = all.size.toLong()
        val raw = (slot * slotStep) % size
        val index = ((raw + size) % size).toInt()
        return all[index]
    }
}
