package com.example.aiquizzone

import kotlin.math.roundToInt

import java.net.HttpURLConnection
import java.net.URL
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import android.app.Activity
import android.os.Bundle
import android.os.CountDownTimer
import android.graphics.Color
import android.graphics.pdf.PdfDocument
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import android.graphics.Path
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.*
import android.text.InputType
import android.content.res.ColorStateList
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ImageSpan
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import android.text.TextPaint
import android.text.style.MetricAffectingSpan
import java.util.Calendar
import java.util.Locale
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.Query
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.firestore.FirebaseFirestore
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.ApiException
class GoogleLogoDrawable : Drawable() {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 5f
        strokeCap = Paint.Cap.BUTT
    }

    override fun draw(canvas: Canvas) {
        val b = bounds
        val rect = RectF(
            b.left + 5f,
            b.top + 5f,
            b.right - 5f,
            b.bottom - 5f
        )

        // Google Red - Top
        paint.color = Color.rgb(234, 67, 53)
        canvas.drawArc(rect, 225f, 90f, false, paint)

        // Google Yellow - Left
        paint.color = Color.rgb(251, 188, 5)
        canvas.drawArc(rect, 135f, 90f, false, paint)

        // Google Green - Bottom
        paint.color = Color.rgb(52, 168, 83)
        canvas.drawArc(rect, 45f, 90f, false, paint)

        // Google Blue - Right
        paint.color = Color.rgb(66, 133, 244)
        canvas.drawArc(rect, 315f, 90f, false, paint)

        // Blue horizontal line
        paint.color = Color.rgb(66, 133, 244)
        canvas.drawLine(
            rect.centerX(),
            rect.centerY(),
            rect.right,
            rect.centerY(),
            paint
        )
    }

    override fun setAlpha(alpha: Int) {
        paint.alpha = alpha
    }

    override fun setColorFilter(
        colorFilter: android.graphics.ColorFilter?
    ) {
        paint.colorFilter = colorFilter
    }

    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    override fun getIntrinsicWidth() = 32
    override fun getIntrinsicHeight() = 32
}

class TextUpShiftSpan(private val shift: Int) : MetricAffectingSpan() {
    override fun updateDrawState(tp: TextPaint) {
        tp.baselineShift -= shift
    }

    override fun updateMeasureState(tp: TextPaint) {
        tp.baselineShift -= shift
    }
}
class MainActivity : Activity() {

    private val BASE_URL = "https://ai-quiz-zone-backend.onrender.com"

    private var isGeneratingAI = false
    // AI Quiz Zone — White + Sky Blue professional theme
    private val blue = Color.rgb(8, 126, 186)              // Primary sky blue
    private val mint = Color.rgb(75, 174, 218)             // Secondary blue accent
    private val green = Color.rgb(32, 164, 119)            // Correct / success
    private val red = Color.rgb(228, 91, 101)               // Incorrect / error
    private val orange = Color.rgb(226, 157, 59)     // Warm highlight
    private val darkBackground = Color.rgb(17, 28, 45)
    private val darkCard = Color.rgb(29, 44, 64)
    private val darkField = Color.rgb(38, 55, 77)
    private val lightBackground = Color.rgb(244, 248, 252)
    private val lightCard = Color.WHITE
    private var darkMode = false

    private val pageColor get() = if (darkMode) darkBackground else lightBackground
    private val cardColor get() = if (darkMode) darkCard else lightCard
    private val fieldColor get() = if (darkMode) darkField else Color.rgb(249, 252, 255)
    private val textColor get() = if (darkMode) Color.WHITE else Color.rgb(23, 43, 77)
    private val secondaryColor get() = if (darkMode) Color.rgb(183, 198, 216) else Color.rgb(107, 124, 147)

    private val prefs: android.content.SharedPreferences
        get() {
            val uid = if (::auth.isInitialized) {
                auth.currentUser?.uid ?: "guest"
            } else {
                "guest"
            }

            return getSharedPreferences(
                "ai_quiz_zone_$uid",
                MODE_PRIVATE
            )
        }
    private lateinit var auth: FirebaseAuth
    private val db by lazy { FirebaseFirestore.getInstance() }
    private var current = "Splash"
    private var selectedTab = "Home"
    private var pendingPdfText = ""
    private val RC_CREATE_PDF = 9002
    private var userName = "Quiz Player"
    private var userEmail = ""
    private var selectedCategory = "General Knowledge"
    private var selectedDifficulty = "Easy"
    private var questionIndex = 0
    private var questionAnswered = false
    private var score = 0
    private var correctCount = 0
    private var wrongCount = 0
    private var totalTime = 0
    private var secondsLeft = 20
    private var quizQuestions: List<Question> = emptyList()
    private var specialQuizMode = false
    private var isDailyChallenge = false
    private var isRandomQuiz = false
    private var isRevisionMode = false
    private var sessionReview = JSONArray()
    private var soundOn = true
    private var notificationsOn = true
    private var timer: CountDownTimer? = null

    private lateinit var root: LinearLayout
    private lateinit var body: LinearLayout
    private lateinit var timerLabel: TextView
    private lateinit var feedbackLabel: TextView
    private lateinit var nextButton: Button


    data class Question(
        val question: String,
        val options: List<String> = emptyList(),
        val answer: Int = -1,
        val explanation: String = "",
        val difficulty: String = "Medium",
        val type: String = "MCQ",
        val correctAnswer: String = "",
        val acceptedAnswers: List<String> = emptyList(),
        val marks: Int = 1
    )

    private fun q(text: String, a: String, b: String, c: String, d: String,
                  answer: Int, explanation: String, level: String) =
        Question(text, listOf(a, b, c, d), answer, explanation, level)

    /*
     * Each category contains 10 Easy, 10 Medium and 10 Hard questions.
     * Question data is local and does not require Firebase or internet.
     */
    private val questionBank: Map<String, List<Question>> = mapOf(

        "General Knowledge" to listOf(
            q("Which planet is called the Red Planet?","Earth","Mars","Jupiter","Venus",1,"Iron oxide gives Mars its reddish appearance.","Easy"),
            q("Which is the largest ocean?","Atlantic","Indian","Arctic","Pacific",3,"The Pacific is the largest ocean on Earth.","Easy"),
            q("How many days are in a leap year?","365","366","364","360",1,"A leap year has 366 days.","Easy"),
            q("Which is the largest continent?","Africa","Europe","Asia","Australia",2,"Asia is the largest continent by area.","Easy"),
            q("What is the capital of Japan?","Seoul","Tokyo","Beijing","Bangkok",1,"Tokyo is Japan's capital.","Easy"),
            q("How many colors are traditionally named in a rainbow?","Five","Six","Seven","Eight",2,"The traditional description lists seven colors.","Easy"),
            q("Which animal is known as the ship of the desert?","Horse","Camel","Donkey","Elephant",1,"Camels are adapted to desert travel.","Easy"),
            q("How many hours are in one day?","12","18","24","30",2,"One day has 24 hours.","Easy"),
            q("Which is the smallest continent?","Europe","Australia","South America","Antarctica",1,"Australia is the smallest continent by land area.","Easy"),
            q("Which instrument measures temperature?","Barometer","Thermometer","Compass","Altimeter",1,"A thermometer measures temperature.","Easy"),

            q("Which country has the city of Istanbul?","Greece","Türkiye","Egypt","Spain",1,"Istanbul is a major city in Türkiye.","Medium"),
            q("What is the currency of the United Kingdom?","Euro","Pound sterling","Dollar","Franc",1,"The UK's currency is the pound sterling.","Medium"),
            q("Which line divides Earth into Northern and Southern Hemispheres?","Prime Meridian","Equator","Tropic of Cancer","Arctic Circle",1,"The Equator is at zero degrees latitude.","Medium"),
            q("Which is the world's largest hot desert?","Gobi","Sahara","Kalahari","Arabian",1,"The Sahara is the largest hot desert.","Medium"),
            q("Which country is famous for the ancient city of Petra?","Jordan","Lebanon","Oman","Iraq",0,"Petra is an archaeological city in Jordan.","Medium"),
            q("What is the official language of Brazil?","Spanish","Portuguese","French","English",1,"Brazil's official language is Portuguese.","Medium"),
            q("Which mountain range contains Mount Everest?","Andes","Alps","Himalayas","Rockies",2,"Everest is in the Himalayas.","Medium"),
            q("Which ocean lies between Africa and Australia?","Atlantic","Indian","Pacific","Arctic",1,"The Indian Ocean lies between them.","Medium"),
            q("What is the capital of Canada?","Toronto","Vancouver","Ottawa","Montreal",2,"Ottawa is Canada's capital.","Medium"),
            q("Which is the longest river in South America?","Amazon","Nile","Danube","Thames",0,"The Amazon is the longest river in South America.","Medium"),

            q("Which strait connects the Persian Gulf with the Gulf of Oman?","Malacca","Hormuz","Bering","Gibraltar",1,"The Strait of Hormuz connects these waters.","Hard"),
            q("Which country contains the historical region of Transylvania?","Romania","Hungary","Serbia","Bulgaria",0,"Transylvania is a region of Romania.","Hard"),
            q("What is the world's deepest known ocean trench?","Tonga Trench","Java Trench","Mariana Trench","Puerto Rico Trench",2,"The Mariana Trench is the deepest known ocean trench.","Hard"),
            q("Which sea has no coastline and is defined by ocean currents?","Coral Sea","Sargasso Sea","Black Sea","Baltic Sea",1,"The Sargasso Sea is bounded by currents.","Hard"),
            q("Which country was formerly known as Abyssinia?","Ethiopia","Eritrea","Somalia","Sudan",0,"Abyssinia was a historical name for Ethiopia.","Hard"),
            q("Which canal links the Mediterranean Sea to the Red Sea?","Panama Canal","Kiel Canal","Suez Canal","Corinth Canal",2,"The Suez Canal connects the Mediterranean and Red Seas.","Hard"),
            q("Which is the only country that borders both the Caspian Sea and Persian Gulf?","Iran","Azerbaijan","Kazakhstan","Turkmenistan",0,"Iran borders both bodies of water.","Hard"),
            q("Which European capital stands on the River Tagus?","Lisbon","Madrid","Rome","Vienna",0,"Lisbon is located on the Tagus estuary.","Hard"),
            q("Which country has the exclave of Kaliningrad?","Poland","Russia","Lithuania","Latvia",1,"Kaliningrad is a Russian exclave on the Baltic Sea.","Hard"),
            q("Which African lake is the source region of the White Nile?","Lake Chad","Lake Victoria","Lake Tanganyika","Lake Malawi",1,"The White Nile's main source is associated with Lake Victoria.","Hard")
        ),

        "Science" to listOf(
            q("What is the chemical formula of water?","CO2","O2","H2O","NaCl",2,"Water contains two hydrogen atoms and one oxygen atom.","Easy"),
            q("Which organ pumps blood?","Lungs","Heart","Brain","Kidney",1,"The heart pumps blood around the body.","Easy"),
            q("Which gas do plants absorb during photosynthesis?","Oxygen","Nitrogen","Carbon dioxide","Hydrogen",2,"Plants use carbon dioxide in photosynthesis.","Easy"),
            q("What is the center of an atom called?","Electron","Nucleus","Molecule","Shell",1,"The nucleus is at the center of an atom.","Easy"),
            q("Which planet is closest to the Sun?","Venus","Earth","Mercury","Mars",2,"Mercury is the closest planet to the Sun.","Easy"),
            q("Which state of matter has a fixed shape?","Liquid","Gas","Solid","Plasma",2,"A solid maintains its shape under ordinary conditions.","Easy"),
            q("What do humans use to breathe?","Gills","Lungs","Fins","Scales",1,"Humans breathe using their lungs.","Easy"),
            q("Which part of a plant usually absorbs water?","Flower","Root","Fruit","Leaf",1,"Roots absorb water and minerals from soil.","Easy"),
            q("What is Earth's natural satellite?","Sun","Moon","Mars","Titan",1,"The Moon is Earth's natural natural satellite.","Easy"),
            q("Which force pulls objects toward Earth?","Magnetism","Friction","Gravity","Tension",2,"Gravity attracts objects toward Earth's center.","Easy"),

            q("What is the SI unit of force?","Joule","Watt","Newton","Pascal",2,"Force is measured in newtons.","Medium"),
            q("Which vitamin can the skin produce with sunlight exposure?","Vitamin A","Vitamin B12","Vitamin C","Vitamin D",3,"Sunlight enables vitamin D production in skin.","Medium"),
            q("Which blood cells help fight infection?","Red cells","White cells","Platelets","Plasma cells only",1,"White blood cells are part of immune defense.","Medium"),
            q("What is the pH of a neutral solution at room temperature?","0","5","7","14",2,"A neutral solution has a pH of about 7.","Medium"),
            q("Which part of the cell contains most genetic material?","Nucleus","Ribosome","Cell wall","Vacuole",0,"In eukaryotic cells, most DNA is in the nucleus.","Medium"),
            q("Which gas is most abundant in Earth's atmosphere?","Oxygen","Nitrogen","Carbon dioxide","Argon",1,"Nitrogen makes up about 78% of dry air.","Medium"),
            q("What is the process by which liquid changes into gas?","Freezing","Condensation","Evaporation","Melting",2,"Evaporation changes a liquid into vapor.","Medium"),
            q("Which instrument records earthquakes?","Thermometer","Seismograph","Hygrometer","Anemometer",1,"A seismograph records ground motion.","Medium"),
            q("Which particle has a negative electric charge?","Proton","Neutron","Electron","Nucleus",2,"Electrons carry negative charge.","Medium"),
            q("Which molecule carries genetic instructions?","ATP","DNA","Glucose","Hemoglobin",1,"DNA stores hereditary information.","Medium"),

            q("What is the approximate speed of light in vacuum?","3 × 10^6 m/s","3 × 10^8 m/s","3 × 10^10 m/s","300 m/s",1,"Light travels at approximately 3 × 10^8 metres per second.","Hard"),
            q("Which law states that pressure times volume is constant at fixed temperature for a fixed gas amount?","Boyle's law","Ohm's law","Faraday's law","Hooke's law",0,"Boyle's law describes the inverse pressure-volume relationship.","Hard"),
            q("What is the oxidation state of oxygen in most compounds?","+1","-1","-2","+2",2,"Oxygen usually has an oxidation state of -2.","Hard"),
            q("Which cell organelle is the main site of aerobic respiration?","Golgi body","Mitochondrion","Lysosome","Ribosome",1,"Mitochondria generate much of a cell's ATP aerobically.","Hard"),
            q("Which type of bond involves sharing electron pairs?","Ionic","Covalent","Metallic only","Hydrogen only",1,"Covalent bonds involve shared electron pairs.","Hard"),
            q("What is the SI unit of electric capacitance?","Ohm","Tesla","Farad","Henry",2,"Capacitance is measured in farads.","Hard"),
            q("Which scientist formulated the three laws of planetary motion?","Newton","Kepler","Galileo","Bohr",1,"Johannes Kepler formulated the laws of planetary motion.","Hard"),
            q("Which enzyme unwinds DNA during replication?","Ligase","Helicase","Amylase","Lipase",1,"Helicase separates the DNA strands.","Hard"),
            q("What is the approximate Avogadro constant?","6.022 × 10^23","3.00 × 10^8","9.81","1.602 × 10^-19",0,"One mole contains approximately 6.022 × 10^23 entities.","Hard"),
            q("Which phenomenon explains the bending of light when it enters another medium?","Diffraction","Refraction","Interference","Polarization",1,"Refraction is the change in direction due to a change in wave speed.","Hard")
        ),

        "Technology" to listOf(
            q("Which language is commonly used for modern Android apps?","Kotlin","HTML only","SQL only","CSS only",0,"Kotlin is officially supported for Android development.","Easy"),
            q("What does CPU stand for?","Central Processing Unit","Computer Personal Unit","Central Program Utility","Control Processing User",0,"CPU means Central Processing Unit.","Easy"),
            q("Which device is used to input text?","Monitor","Keyboard","Speaker","Printer",1,"A keyboard is used to enter text.","Easy"),
            q("What does RAM stand for?","Read Access Memory","Random Access Memory","Run Application Module","Remote Access Machine",1,"RAM means Random Access Memory.","Easy"),
            q("Which device displays visual output?","Monitor","Mouse","Microphone","Scanner",0,"A monitor displays visual information.","Easy"),
            q("Which of these is an operating system?","Python","Windows","HTML","SQL",1,"Windows is an operating system.","Easy"),
            q("Which symbol is commonly used in an email address?","#","@","&","%",1,"The at sign separates the user name and domain.","Easy"),
            q("Which device connects a computer to a network?","Router","Keyboard","Projector","Webcam",0,"A router forwards data between networks.","Easy"),
            q("What does USB commonly stand for?","Universal Serial Bus","United System Board","User Storage Base","Universal Software Bit",0,"USB means Universal Serial Bus.","Easy"),
            q("Which one is a web browser?","Linux","Chrome","Excel","Android",1,"Chrome is a web browser.","Easy"),

            q("Which protocol is commonly used for secure websites?","FTP","HTTP","HTTPS","SMTP",2,"HTTPS protects web traffic using TLS encryption.","Medium"),
            q("Which data structure follows FIFO?","Stack","Queue","Tree","Graph",1,"A queue follows First In, First Out.","Medium"),
            q("What does SQL primarily manage?","Relational databases","Image editing","Audio playback","Screen brightness",0,"SQL is used to query and manage relational databases.","Medium"),
            q("Which number system uses only 0 and 1?","Decimal","Binary","Octal","Hexadecimal",1,"Binary is a base-2 number system.","Medium"),
            q("What is the main purpose of an IP address?","Identify a network interface","Compress images","Encrypt a password","Format a disk",0,"An IP address identifies an interface on an IP network.","Medium"),
            q("Which Git command creates a local copy of a repository?","push","clone","commit","merge",1,"git clone copies a repository to the local machine.","Medium"),
            q("Which HTML element creates a hyperlink?","<p>","<a>","<h1>","<img>",1,"The anchor element creates hyperlinks.","Medium"),
            q("Which language is primarily used to style web pages?","CSS","SQL","C","Bash",0,"CSS controls the presentation and layout of web pages.","Medium"),
            q("What does API stand for?","Application Programming Interface","Automated Program Internet","Applied Protocol Input","Application Process Integration",0,"An API defines how software components communicate.","Medium"),
            q("Which memory is typically volatile?","SSD","ROM","RAM","DVD",2,"RAM generally loses its contents when power is removed.","Medium"),

            q("What is the time complexity of binary search on a sorted array?","O(n)","O(log n)","O(n²)","O(1) always",1,"Binary search halves the remaining search space each step.","Hard"),
            q("Which protocol provides reliable, ordered byte-stream delivery?","UDP","TCP","IP only","ARP",1,"TCP provides reliable, ordered data delivery.","Hard"),
            q("What does ACID stand for in database transactions?","Atomicity Consistency Isolation Durability","Access Control Integrity Data","Array Column Index Database","Atomic Cache Input Design",0,"ACID describes four key transaction properties.","Hard"),
            q("Which scheduling algorithm assigns a fixed time slice to each process?","FCFS","Round Robin","Shortest Job First","Priority only",1,"Round Robin gives each process a time quantum.","Hard"),
            q("Which normal form removes partial dependency on a composite key?","1NF","2NF","3NF","BCNF only",1,"Second Normal Form removes partial key dependencies.","Hard"),
            q("Which cryptographic method uses a public and a private key?","Symmetric encryption","Asymmetric encryption","Hashing only","Run-length encoding",1,"Asymmetric cryptography uses a key pair.","Hard"),
            q("In object-oriented programming, what is polymorphism?","One interface, multiple forms","Hiding all data","Copying a file","Sorting an array",0,"Polymorphism allows a common interface to represent different types.","Hard"),
            q("Which layer of the OSI model is responsible for routing?","Physical","Data Link","Network","Session",2,"The Network layer handles logical addressing and routing.","Hard"),
            q("What is a race condition?","A timing-dependent access bug","A type of loop","A disk partition","A compression method",0,"A race condition occurs when outcome depends on event timing.","Hard"),
            q("Which structure is commonly used for function-call management?","Queue","Call stack","Hash table","Heap file",1,"Function calls and local execution contexts are managed using a stack.","Hard")
        ),

        "History" to listOf(
            q("Who commissioned the Taj Mahal?","Akbar","Shah Jahan","Babur","Aurangzeb",1,"Mughal emperor Shah Jahan commissioned the Taj Mahal.","Easy"),
            q("Who was the first person to walk on the Moon?","Yuri Gagarin","Neil Armstrong","Buzz Aldrin","Michael Collins",1,"Neil Armstrong stepped onto the Moon in 1969.","Easy"),
            q("The ancient pyramids of Giza belong to which civilization?","Roman","Greek","Egyptian","Persian",2,"The pyramids of Giza were built in ancient Egypt.","Easy"),
            q("In which year did World War II end?","1942","1945","1948","1950",1,"World War II ended in 1945.","Easy"),
            q("Who founded the Mughal Empire in India?","Akbar","Babur","Humayun","Shah Jahan",1,"Babur founded the Mughal Empire in 1526.","Easy"),
            q("The Great Wall is located in which country?","Japan","India","China","Korea",2,"The Great Wall is in China.","Easy"),
            q("Who was the first President of the United States?","Abraham Lincoln","George Washington","John Adams","Thomas Jefferson",1,"George Washington was the first US president.","Easy"),
            q("Which ancient city was buried by the eruption of Mount Vesuvius?","Athens","Pompeii","Sparta","Carthage",1,"Pompeii was buried in the eruption of AD 79.","Easy"),
            q("Which ship sank in 1912 on its maiden voyage?","Lusitania","Titanic","Mayflower","Endeavour",1,"The Titanic sank in April 1912.","Easy"),
            q("Who was known as the Maid of Orléans?","Cleopatra","Joan of Arc","Elizabeth I","Marie Curie",1,"Joan of Arc is known by that title.","Easy"),

            q("In which year did the French Revolution begin?","1776","1789","1815","1848",1,"The French Revolution began in 1789.","Medium"),
            q("Which civilization developed cuneiform writing?","Sumerians","Aztecs","Incas","Vikings",0,"Cuneiform developed in ancient Mesopotamia, especially Sumer.","Medium"),
            q("Who was the first Mughal emperor?","Akbar","Babur","Jahangir","Humayun",1,"Babur established Mughal rule in northern India.","Medium"),
            q("Which treaty formally ended World War I between Germany and the Allies?","Treaty of Paris","Treaty of Versailles","Treaty of Rome","Treaty of Utrecht",1,"The Treaty of Versailles was signed in 1919.","Medium"),
            q("Which empire was ruled by Suleiman the Magnificent?","Mongol","Ottoman","Roman","Mali",1,"Suleiman ruled the Ottoman Empire.","Medium"),
            q("Who led the Indian independence movement through nonviolent resistance?","Subhas Chandra Bose","Mahatma Gandhi","Bhagat Singh","Jawaharlal Nehru",1,"Gandhi became a central leader of nonviolent resistance.","Medium"),
            q("Which ancient Greek city is associated with the birth of democracy?","Sparta","Athens","Corinth","Thebes",1,"Athenian democracy developed in ancient Athens.","Medium"),
            q("The Renaissance began in which present-day country?","France","Italy","Germany","England",1,"The Renaissance began in Italian city-states.","Medium"),
            q("Which explorer reached the Americas in 1492 under the Spanish crown?","Vasco da Gama","Christopher Columbus","Ferdinand Magellan","James Cook",1,"Columbus's 1492 voyage reached the Caribbean.","Medium"),
            q("Which dynasty built much of the Alhambra palace complex?","Umayyad","Nasrid","Abbasid","Safavid",1,"The Nasrid dynasty developed the Alhambra in Granada.","Medium"),

            q("Which agreement partitioned British India into India and Pakistan in 1947?","Lucknow Pact","Indian Independence Act","Simla Agreement","Gandhi-Irwin Pact",1,"The Indian Independence Act 1947 provided for the partition and independence.","Hard"),
            q("Who was the Byzantine emperor during the fall of Constantinople in 1453?","Justinian I","Constantine XI","Basil II","Heraclius",1,"Constantine XI was the last Byzantine emperor.","Hard"),
            q("Which 1648 settlement ended the Thirty Years' War?","Peace of Augsburg","Peace of Westphalia","Treaty of Tordesillas","Congress of Vienna",1,"The Peace of Westphalia ended the Thirty Years' War.","Hard"),
            q("Which ruler issued the Edict of Milan in 313 CE with Licinius?","Nero","Constantine I","Trajan","Diocletian",1,"Constantine and Licinius agreed to religious toleration in 313.","Hard"),
            q("Which West African empire was famously ruled by Mansa Musa?","Songhai","Mali","Ghana","Benin",1,"Mansa Musa ruled the Mali Empire.","Hard"),
            q("Which battle in 1066 led to the Norman conquest of England?","Agincourt","Hastings","Bannockburn","Bosworth",1,"William the Conqueror defeated Harold at Hastings.","Hard"),
            q("Which document limited the power of the English king in 1215?","Bill of Rights","Magna Carta","Petition of Right","Act of Settlement",1,"Magna Carta was sealed by King John in 1215.","Hard"),
            q("Which ancient Indian ruler promoted Buddhism after the Kalinga War?","Chandragupta Maurya","Ashoka","Harsha","Kanishka",1,"Ashoka embraced and promoted Buddhist principles after the war.","Hard"),
            q("Which conference of 1884–85 regulated European colonization in Africa?","Yalta Conference","Berlin Conference","Potsdam Conference","Bandung Conference",1,"The Berlin Conference formalized rules for European claims in Africa.","Hard"),
            q("Which Persian ruler founded the Achaemenid Empire?","Darius III","Cyrus the Great","Xerxes II","Artaxerxes III",1,"Cyrus the Great established the Achaemenid Empire.","Hard")
        ),

        "Sports" to listOf(
            q("How many players are on a football team on the field?","9","10","11","12",2,"A football team fields eleven players.","Easy"),
            q("Which sport uses a bat and ball?","Swimming","Cricket","Boxing","Tennis",1,"Cricket is played with a bat and ball.","Easy"),
            q("How many rings are in the Olympic symbol?","Four","Five","Six","Seven",1,"The Olympic symbol has five interlocking rings.","Easy"),
            q("Wimbledon is associated with which sport?","Football","Cricket","Tennis","Hockey",2,"Wimbledon is a major tennis championship.","Easy"),
            q("How many players from one basketball team are on court?","4","5","6","7",1,"Each basketball team has five players on court.","Easy"),
            q("Which sport is played at the Tour de France?","Running","Cycling","Skiing","Rowing",1,"The Tour de France is a road cycling race.","Easy"),
            q("In which sport is a shuttlecock used?","Squash","Badminton","Table tennis","Volleyball",1,"Badminton is played with a shuttlecock.","Easy"),
            q("How many bases are on a baseball field?","Three","Four","Five","Six",1,"A baseball diamond has four bases.","Easy"),
            q("Which sport uses a puck?","Rugby","Ice hockey","Cricket","Golf",1,"Ice hockey is played using a puck.","Easy"),
            q("What is the standard length of an outdoor marathon?","21.1 km","42.195 km","50 km","10 km",1,"A marathon is 42.195 kilometres.","Easy"),

            q("How many points is a free throw worth in basketball?","One","Two","Three","Four",0,"A successful free throw is worth one point.","Medium"),
            q("Which country hosted the first modern Olympic Games in 1896?","France","Greece","Italy","Germany",1,"The first modern Games were held in Athens, Greece.","Medium"),
            q("In tennis, what score follows 30 in a standard game?","35","40","45","50",1,"The next point after 30 is called 40.","Medium"),
            q("How long is one half in a standard association football match, excluding added time?","35 minutes","40 minutes","45 minutes","50 minutes",2,"A standard half lasts 45 minutes.","Medium"),
            q("Which trophy is awarded to the winner of the men's FIFA World Cup?","Stanley Cup","FIFA World Cup Trophy","Davis Cup","Webb Ellis Cup",1,"The FIFA World Cup Trophy is awarded to the champions.","Medium"),
            q("In cricket, how many legal deliveries are in a standard over?","4","5","6","8",2,"A standard over contains six legal deliveries.","Medium"),
            q("Which swimming stroke is generally swum face-down with alternating arm movements?","Backstroke","Freestyle","Breaststroke","Butterfly",1,"Freestyle commonly uses the front crawl technique.","Medium"),
            q("Which country won the first men's FIFA World Cup in 1930?","Brazil","Italy","Uruguay","Argentina",2,"Uruguay won the inaugural tournament.","Medium"),
            q("What is the maximum score with one dart in standard darts?","20","40","50","60",3,"A treble 20 scores 60 points with one dart.","Medium"),
            q("Which athletics event combines ten track and field disciplines?","Heptathlon","Decathlon","Pentathlon","Triathlon",1,"The decathlon consists of ten events.","Medium"),

            q("In cricket, what is the term for a batter dismissed without scoring?","Duck","Bye","Wide","Maiden",0,"A duck means a batter was dismissed for zero runs.","Hard"),
            q("Which chess piece moves in an L-shape?","Bishop","Knight","Rook","Queen",1,"The knight moves in an L-shaped pattern.","Hard"),
            q("In Formula One, what flag indicates the end of a session or race?","Yellow","Red","Chequered","Blue",2,"The chequered flag signals the finish.","Hard"),
            q("Which country has won the most men's Rugby World Cup titles through 2023?","England","South Africa","Australia","France",1,"South Africa had four titles through the 2023 tournament.","Hard"),
            q("In tennis, what is a score of zero called?","Nil","Love","Blank","Duck",1,"Zero is called love in tennis scoring.","Hard"),
            q("Which athletics event uses a heavy metal ball thrown from a circle?","Discus","Shot put","Hammer throw","Javelin",1,"Shot put involves putting a heavy metal ball.","Hard"),
            q("In volleyball, how many touches may a team usually make before returning the ball?","Two","Three","Four","Five",1,"A team normally has up to three touches.","Hard"),
            q("Which cycling race includes the famous Alpe d'Huez climb?","Giro d'Italia","Tour de France","Vuelta a España","Paris-Roubaix",1,"Alpe d'Huez is a well-known Tour de France climb.","Hard"),
            q("What is the term for three strikes in a row in ten-pin bowling?","Spare","Turkey","Split","Open frame",1,"Three consecutive strikes are called a turkey.","Hard"),
            q("Which chess title is awarded by FIDE to elite players meeting its criteria?","Grandmaster","Champion only","Master of Sport","International Referee",0,"Grandmaster is a top FIDE player title.","Hard")
        ),

        "Math" to listOf(
            q("What is 9 × 7?","56","63","72","79",1,"9 multiplied by 7 equals 63.","Easy"),
            q("How many sides does a hexagon have?","Five","Six","Seven","Eight",1,"A hexagon has six sides.","Easy"),
            q("What is 100 divided by 4?","20","25","30","40",1,"100 divided by 4 equals 25.","Easy"),
            q("What is the square of 8?","16","32","64","81",2,"8 multiplied by 8 equals 64.","Easy"),
            q("What is 12 + 19?","29","30","31","32",2,"12 plus 19 equals 31.","Easy"),
            q("What is 50% of 80?","20","30","40","50",2,"Half of 80 is 40.","Easy"),
            q("What is the perimeter of a square with side 5 cm?","10 cm","15 cm","20 cm","25 cm",2,"Perimeter is four times the side: 4 × 5 = 20 cm.","Easy"),
            q("What is 3 cubed?","9","18","27","36",2,"3 × 3 × 3 equals 27.","Easy"),
            q("Which number is prime?","9","15","17","21",2,"17 has no positive divisors other than 1 and itself.","Easy"),
            q("What is the value of 7 + 6 × 2 using order of operations?","26","19","20","14",1,"Multiplication first: 7 + 12 = 19.","Easy"),

            q("What is 15% of 200?","20","25","30","35",2,"15 percent of 200 is 30.","Medium"),
            q("What is 12 squared?","124","132","144","156",2,"12 × 12 equals 144.","Medium"),
            q("Solve: 3x + 5 = 20.","3","5","7","10",1,"Subtract 5 then divide by 3: x = 5.","Medium"),
            q("What is the area of a triangle with base 10 and height 6?","16","30","60","120",1,"Area is one-half × base × height = 30.","Medium"),
            q("What is the mean of 4, 6, 8 and 10?","6","7","8","9",1,"Their sum is 28; 28 divided by 4 is 7.","Medium"),
            q("What is the next number: 2, 6, 18, 54, ...?","108","126","162","216",2,"Each term is multiplied by 3; 54 × 3 = 162.","Medium"),
            q("What is the sum of angles in a triangle?","90°","180°","270°","360°",1,"The interior angles of a Euclidean triangle total 180 degrees.","Medium"),
            q("If a fair coin is tossed once, what is the probability of heads?","0","1/4","1/2","1",2,"There are two equally likely outcomes.","Medium"),
            q("What is the value of √169?","11","12","13","14",2,"13 × 13 = 169.","Medium"),
            q("Convert 0.75 into a fraction in simplest form.","1/2","2/3","3/4","4/5",2,"0.75 = 75/100 = 3/4.","Medium"),

            q("What is the derivative of x² with respect to x?","x","2x","x³","2",1,"Using the power rule, d(x²)/dx = 2x.","Hard"),
            q("What is the determinant of [[2, 3], [1, 4]]?","5","8","11","-5",0,"The determinant is 2×4 − 3×1 = 5.","Hard"),
            q("Evaluate log base 2 of 32.","3","4","5","6",2,"2 to the power 5 equals 32.","Hard"),
            q("What is the sum of the first 10 positive integers?","45","50","55","60",2,"The sum is 10×11/2 = 55.","Hard"),
            q("If f(x)=3x−7, what is f inverse of x?","(x−7)/3","(x+7)/3","3x+7","7−3x",1,"Set y=3x−7 and solve x=(y+7)/3.","Hard"),
            q("What is the value of sin 30°?","0","1/2","√2/2","1",1,"The sine of 30 degrees is one-half.","Hard"),
            q("What is the coefficient of x² in (x + 3)(2x² − x + 4)?","2","5","6","12",1,"The x² terms are 2x² and −3x², giving −1; correction: expansion gives 2x³+5x²+x+12, so coefficient is 5.","Hard"),
            q("What is the limit of (x²−1)/(x−1) as x approaches 1?","0","1","2","Undefined",2,"Factor to (x−1)(x+1)/(x−1), leaving a limit of 2.","Hard"),
            q("How many ways can 3 distinct books be arranged in a row?","3","6","9","12",1,"There are 3! = 6 arrangements.","Hard"),
            q("What is the solution set of x² − 5x + 6 = 0?","1 and 6","2 and 3","-2 and -3","0 and 5",1,"Factor as (x−2)(x−3)=0.","Hard")
        )
    )

    private val categories = listOf("General Knowledge", "Science", "Technology", "History", "Sports", "Math")
    private fun questionsForCategory() = if (quizQuestions.isNotEmpty()) quizQuestions
    else questionBank[selectedCategory].orEmpty().filter { it.difficulty == selectedDifficulty }

    private fun bookmarkData(): JSONArray = try { JSONArray(prefs.getString("bookmarks", "[]")) } catch (_: Exception) { JSONArray() }
    private fun revisionData(): JSONArray = try {
        JSONArray(prefs.getString("wrong_questions", "[]"))
    } catch (_: Exception) {
        JSONArray()
    }

    private fun isBookmarked(question: String): Boolean {
        val a = bookmarkData()
        for (i in 0 until a.length()) if (a.optString(i) == question) return true
        return false
    }
    private fun toggleBookmark(question: String) {
        val wasBookmarked = isBookmarked(question)

        val a = bookmarkData()
        val next = JSONArray()

        for (i in 0 until a.length()) {
            if (a.optString(i) != question) {
                next.put(a.optString(i))
            }
        }

        if (!wasBookmarked) {
            next.put(question)
        }

        // Save locally
        prefs.edit()
            .putString("bookmarks", next.toString())
            .apply()

        val uid = auth.currentUser?.uid

        if (uid == null) {
            Toast.makeText(this, "Please login first.", Toast.LENGTH_SHORT).show()
            return
        }

        val bookmarkCollection = db.collection("users")
            .document(uid)
            .collection("bookmarks")

        // Sync with Firestore
        bookmarkCollection
            .whereEqualTo("question", question)
            .get()
            .addOnSuccessListener { snapshot ->

                if (wasBookmarked) {
                    for (document in snapshot.documents) {
                        document.reference.delete()
                    }

                    Toast.makeText(
                        this,
                        "Bookmark removed",
                        Toast.LENGTH_SHORT
                    ).show()

                } else {
                    if (snapshot.isEmpty) {
                        bookmarkCollection.add(
                            mapOf("question" to question)
                        )
                    }

                    Toast.makeText(
                        this,
                        "Question bookmarked",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
            .addOnFailureListener { error ->
                Toast.makeText(
                    this,
                    "Bookmark sync failed: ${error.message}",
                    Toast.LENGTH_LONG
                ).show()
            }
    }


    private fun todayKey(): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    private fun currentDailyStreak(): Int =
        prefs.getInt("daily_streak", 0)

    private fun bestDailyStreak(): Int =
        prefs.getInt("daily_best_streak", 0)

    private fun updateDailyStreak() {
        val today = todayKey()
        val lastCompleted = prefs.getString("daily_last_completed", "") ?: ""
        var currentStreak = currentDailyStreak()
        var bestStreak = bestDailyStreak()

        if (lastCompleted != today) {
            val calendar = Calendar.getInstance()
            calendar.add(Calendar.DAY_OF_YEAR, -1)
            val yesterday = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(calendar.time)
            currentStreak = if (lastCompleted == yesterday) currentStreak + 1 else 1
            bestStreak = maxOf(bestStreak, currentStreak)
            prefs.edit()
                .putInt("daily_streak", currentStreak)
                .putInt("daily_best_streak", bestStreak)
                .putString("daily_last_completed", today)
                .apply()
        }

        val uid = auth.currentUser?.uid ?: return
        db.collection("users").document(uid)
            .collection("dailyStats").document("streak")
            .set(mapOf(
                "currentStreak" to currentStreak,
                "bestStreak" to bestStreak,
                "lastCompleted" to today,
                "updatedAt" to System.currentTimeMillis()
            ))
    }

    private fun launchDailyChallenge() {
        val day = todayKey()
        val uid = auth.currentUser?.uid

        if (uid == null) {
            Toast.makeText(this, "Please login first.", Toast.LENGTH_SHORT).show()
            return
        }

        // Local check first so the feature works without a connection.
        if (prefs.getString("daily_completed", "") == day) {
            Toast.makeText(this, "Today's Daily Challenge is already completed. Come back tomorrow!", Toast.LENGTH_LONG).show()
            return
        }

        val challengeRef = db.collection("users").document(uid)
            .collection("dailyStats").document("challenge")

        challengeRef.get()
            .addOnSuccessListener { document ->
                val cloudCompleted = document.getString("lastCompleted") ?: ""
                if (cloudCompleted == day) {
                    prefs.edit().putString("daily_completed", day).apply()
                    Toast.makeText(this, "Today's Daily Challenge is already completed. Come back tomorrow!", Toast.LENGTH_LONG).show()
                } else {
                    startDailyChallengeQuiz(day)
                }
            }
            .addOnFailureListener {
                // Network unavailable: proceed using the locally generated daily quiz.
                startDailyChallengeQuiz(day)
            }
    }

    private fun startDailyChallengeQuiz(day: String) {
        val dayNumber = day
            .filter { it.isDigit() }
            .takeLast(2)
            .toIntOrNull() ?: 1

        selectedCategory = categories[dayNumber % categories.size]
        selectedDifficulty = "Medium"

        quizQuestions = questionBank[selectedCategory]
            .orEmpty()
            .filter { it.difficulty == selectedDifficulty }
            .shuffled()
            .take(10)

        specialQuizMode = true
        isDailyChallenge = true
        isRevisionMode = false

        startNewQuiz()
    }

    private fun launchSmartRevision() {
        val saved = revisionData()
        val questions = mutableListOf<Question>()

        for (i in 0 until saved.length()) {
            val item = saved.optJSONObject(i) ?: continue

            val questionText = item.optString("question")
            if (questionText.isBlank()) continue

            val type = item.optString("type", "MCQ")

            val optionsJson = item.optJSONArray("options") ?: JSONArray()
            val options = (0 until optionsJson.length())
                .map { optionsJson.optString(it) }

            val acceptedJson =
                item.optJSONArray("accepted_answers") ?: JSONArray()

            val accepted = (0 until acceptedJson.length())
                .map { acceptedJson.optString(it) }

            questions.add(
                Question(
                    question = questionText,
                    options = options,
                    answer = item.optInt("correct", -1),
                    explanation = item.optString(
                        "explanation",
                        item.optString("feedback")
                    ),
                    difficulty = "Revision",
                    type = type,
                    correctAnswer = item.optString("correct_answer_text"),
                    acceptedAnswers = accepted,
                    marks = item.optInt("max_marks", 1).coerceAtLeast(1)
                )
            )
        }

        if (questions.isEmpty()) {
            Toast.makeText(
                this,
                "No wrong answers to revise. Complete a quiz first!",
                Toast.LENGTH_LONG
            ).show()
            return
        }

        selectedCategory = "Smart Revision"
        selectedDifficulty = "Revision"
        quizQuestions = questions

        specialQuizMode = true
        isDailyChallenge = false
        isRevisionMode = true

        startNewQuiz()
    }

    private fun updateRevisionBank() {
        val existing = revisionData()
        val items = LinkedHashMap<String, JSONObject>()

        for (i in 0 until existing.length()) {
            val item = existing.optJSONObject(i) ?: continue
            val question = item.optString("question")

            if (question.isNotBlank()) {
                items[question] = JSONObject(item.toString())
            }
        }

        for (i in 0 until sessionReview.length()) {
            val item = sessionReview.optJSONObject(i) ?: continue
            val question = item.optString("question")

            if (question.isBlank()) continue

            val awarded = item.optInt("score", 0)
            val maximum = item.optInt("max_marks", 1).coerceAtLeast(1)

            if (isRevisionMode) {
                if (awarded >= maximum) {
                    items.remove(question)
                }
            } else if (awarded < maximum) {
                val copy = JSONObject(item.toString())
                copy.put("saved_at", System.currentTimeMillis())
                items[question] = copy
            }
        }

        val updated = JSONArray()

        items.values.forEach {
            updated.put(it)
        }

        // Save locally
        prefs.edit()
            .putString("wrong_questions", updated.toString())
            .apply()

        val uid = auth.currentUser?.uid

        if (uid == null) {
            Toast.makeText(
                this,
                "Please login to sync revision questions.",
                Toast.LENGTH_LONG
            ).show()
            return
        }

        // Save to Firestore
        db.collection("users")
            .document(uid)
            .collection("revisionBank")
            .document("data")
            .set(
                mapOf(
                    "items" to updated.toString(),
                    "updatedAt" to System.currentTimeMillis()
                )
            )
            .addOnFailureListener { error ->
                Toast.makeText(
                    this,
                    "Revision sync failed: ${error.message}",
                    Toast.LENGTH_LONG
                ).show()
            }
    }
    private fun launchRandomQuiz() {
        selectedCategory = categories.random()
        selectedDifficulty = listOf("Easy", "Medium", "Hard").random()
        quizQuestions = questionBank[selectedCategory].orEmpty().filter { it.difficulty == selectedDifficulty }.shuffled().take(10)
        specialQuizMode = true
        isDailyChallenge = false
        isRandomQuiz = true
        isRevisionMode = false
        startNewQuiz()
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        auth = FirebaseAuth.getInstance()

        if (!prefs.getBoolean("light_theme_migrated_v1", false)) {
            darkMode = false
            prefs.edit()
                .putBoolean("dark_mode", false)
                .putBoolean("light_theme_migrated_v1", true)
                .apply()
        } else {
            darkMode = prefs.getBoolean("dark_mode", false)
        }

        soundOn = prefs.getBoolean("sound", true)
        notificationsOn = prefs.getBoolean("notifications", true)

        // Always start at Login. Firebase keeps the session available for
        // account-specific data, but the user must explicitly choose a sign-in method.
        show("Login")
    }
    private val RC_SIGN_IN = 9001

    private fun startGoogleSignIn() {
        val gso = GoogleSignInOptions.Builder(
            GoogleSignInOptions.DEFAULT_SIGN_IN
        )
            .requestIdToken(getString(R.string.default_web_client_id))
            .requestEmail()
            .build()

        val googleSignInClient = GoogleSignIn.getClient(this, gso)
        // Clear the previously selected Google account so the account chooser
        // appears each time and the user can select their own Gmail account.
        googleSignInClient.signOut().addOnCompleteListener {
            startActivityForResult(
                googleSignInClient.signInIntent,
                RC_SIGN_IN
            )
        }
    }
    private fun hashPassword(value: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }

    private fun validEmail(value: String) =
        android.util.Patterns.EMAIL_ADDRESS.matcher(value).matches()

    private fun historyData(): JSONArray = try {
        JSONArray(prefs.getString("history", "[]"))
    } catch (_: Exception) { JSONArray() }

    private fun historyScore(): Int {
        val h = historyData()
        var total = 0
        for (i in 0 until h.length()) total += h.optJSONObject(i)?.optInt("score") ?: 0
        return total
    }

    private fun saveAttempt() {
        val h = historyData()
        val totalQuestions = questionsForCategory().size
        val totalMarks = questionsForCategory().sumOf { it.marks }

        h.put(JSONObject().apply {
            put("category", selectedCategory)
            put("difficulty", selectedDifficulty)
            put("score", score)
            put("total", totalQuestions)
            put("totalMarks", totalMarks)
            put("correct", correctCount)
            put("wrong", wrongCount)
            put(
                "date",
                SimpleDateFormat(
                    "dd MMM yyyy, hh:mm a",
                    Locale.getDefault()
                ).format(Date())
            )
        })

        prefs.edit()
            .putString("history", h.toString())
            .putString("last_review", sessionReview.toString())
            .apply()

        updateRevisionBank()

        if (isRevisionMode) {
            prefs.edit()
                .putInt(
                    "revision_quizzes_completed",
                    prefs.getInt("revision_quizzes_completed", 0) + 1
                )
                .apply()
        }

        val perfectQuiz = totalMarks > 0 && score >= totalMarks

        if (perfectQuiz) {
            prefs.edit()
                .putInt(
                    "perfect_quiz_count",
                    prefs.getInt("perfect_quiz_count", 0) + 1
                )
                .apply()
        }

        val uid = auth.currentUser?.uid

        if (uid != null) {

            // Save quiz history
            db.collection("users")
                .document(uid)
                .collection("quizHistory")
                .add(
                    mapOf(
                        "category" to selectedCategory,
                        "difficulty" to selectedDifficulty,
                        "score" to score,
                        "total" to totalQuestions,
                        "totalMarks" to totalMarks,
                        "correct" to correctCount,
                        "wrong" to wrongCount,
                        "date" to System.currentTimeMillis()
                    )
                )
                .addOnFailureListener { error ->
                    Toast.makeText(
                        this,
                        "History sync failed: ${error.message}",
                        Toast.LENGTH_LONG
                    ).show()
                }

            // Update accumulated leaderboard points
            val leaderboardRef = db.collection("leaderboard")
                .document(uid)

            db.runTransaction { transaction ->

                val document = transaction.get(leaderboardRef)

                val previousPoints =
                    document.getLong("totalPoints") ?: 0L

                val newTotalPoints = previousPoints + score.toLong()

                transaction.set(
                    leaderboardRef,
                    mapOf(
                        "name" to userName,
                        "totalPoints" to newTotalPoints,
                        "updatedAt" to System.currentTimeMillis()
                    )
                )

                null
            }.addOnFailureListener { error ->
                Toast.makeText(
                    this,
                    "Leaderboard sync failed: ${error.message}",
                    Toast.LENGTH_LONG
                ).show()
            }

            // Save Daily Challenge completion
            if (isDailyChallenge) {
                val today = todayKey()
                prefs.edit().putString("daily_completed", today).apply()
                updateDailyStreak()

                if (uid != null) db.collection("users")
                    .document(uid)
                    .collection("dailyStats")
                    .document("challenge")
                    .set(
                        mapOf(
                            "lastCompleted" to today,
                            "score" to score,
                            "totalMarks" to totalMarks,
                            "updatedAt" to System.currentTimeMillis()
                        )
                    )
                    .addOnSuccessListener {
                        Toast.makeText(
                            this,
                            "Daily Challenge and Streak synced successfully!",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                    .addOnFailureListener { error ->
                        Toast.makeText(
                            this,
                            "Daily Challenge sync failed: ${error.message}",
                            Toast.LENGTH_LONG
                        ).show()
                    }
            }
        }


        isDailyChallenge = false
        isRandomQuiz = false
        isRevisionMode = false
        specialQuizMode = false
    }

    private fun saveSettings() {
        prefs.edit().putBoolean("dark_mode", darkMode)
            .putBoolean("sound", soundOn)
            .putBoolean("notifications", notificationsOn).apply()
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun rounded(color: Int, radius: Int = 18, stroke: Int = 0): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
            if (stroke != 0) setStroke(dp(1), stroke)
        }

    private fun addSpace(h: Int = 12) {
        body.addView(View(this), LinearLayout.LayoutParams(1, dp(h)))
    }

    private fun addText(value: String, size: Float = 16f, color: Int = textColor,
                        bold: Boolean = false, gravity: Int = Gravity.CENTER): TextView {
        val tv = TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            this.gravity = gravity
            setPadding(dp(7), dp(7), dp(7), dp(7))
            if (bold) setTypeface(null, Typeface.BOLD)
            if (gravity == Gravity.CENTER) textAlignment = View.TEXT_ALIGNMENT_CENTER
        }
        body.addView(tv, LinearLayout.LayoutParams(-1, -2))
        return tv
    }

    private fun addButton(label: String, filled: Boolean = true, action: () -> Unit): Button {
        val b = Button(this).apply {
            text = label
            textSize = 14f
            isAllCaps = false
            setTextColor(if (filled) Color.WHITE else if (darkMode) mint else blue)
            background = rounded(if (filled) blue else cardColor, 16,
                if (filled) 0 else if (darkMode) Color.rgb(65, 91, 120) else Color.rgb(220, 232, 242))
            backgroundTintList = null
            minHeight = dp(50)
            elevation = dp(2).toFloat()
            setOnClickListener { action() }
        }
        body.addView(b, LinearLayout.LayoutParams(-1, dp(52)).apply { bottomMargin = dp(9) })
        return b
    }

    private fun addField(hint: String, password: Boolean = false, email: Boolean = false): EditText {
        val e = EditText(this).apply {
            this.hint = hint
            textSize = 15f
            setSingleLine(true)
            setTextColor(textColor)
            setHintTextColor(if (darkMode) Color.rgb(155, 171, 192) else Color.GRAY)
            setPadding(dp(15), dp(8), dp(15), dp(8))
            background = rounded(fieldColor, 14, if (darkMode) Color.rgb(61, 83, 111) else Color.rgb(220, 232, 242))
            inputType = when {
                password -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
                email -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
                else -> InputType.TYPE_CLASS_TEXT
            }
        }
        body.addView(e, LinearLayout.LayoutParams(-1, dp(55)).apply { bottomMargin = dp(12) })
        return e
    }

    private fun addCard(title: String, description: String = "", icon: String = "", action: (() -> Unit)? = null) {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(16), dp(18), dp(16))
            background = rounded(cardColor, 18, if (darkMode) Color.rgb(49, 68, 94) else Color.rgb(226, 237, 246))
            elevation = dp(2).toFloat()
        }
        box.addView(TextView(this).apply {
            text = if (icon.isBlank()) title else "$icon   $title"
            textSize = 16f
            setTextColor(textColor)
            setTypeface(null, Typeface.BOLD)
        })
        if (description.isNotBlank()) box.addView(TextView(this).apply {
            text = description
            textSize = 13f
            setTextColor(secondaryColor)
            setPadding(0, dp(6), 0, 0)
        })
        body.addView(box, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) })
        if (action != null) box.setOnClickListener { action() }
    }

    private fun addHeader(title: String) {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(cardColor, 16, if (darkMode) Color.rgb(49, 68, 94) else Color.rgb(226, 237, 246))
            setPadding(dp(8), dp(5), dp(15), dp(5))
        }
        bar.addView(TextView(this).apply {
            text = "‹"
            textSize = 32f
            setTextColor(blue)
            gravity = Gravity.CENTER
            background = rounded(if (darkMode) darkField else Color.rgb(230, 243, 250), 50)
            setOnClickListener { goBack() }
        }, LinearLayout.LayoutParams(dp(42), dp(42)))
        bar.addView(TextView(this).apply {
            text = title
            textSize = 18f
            setTextColor(textColor)
            setTypeface(null, Typeface.BOLD)
            setPadding(dp(13), 0, 0, 0)
        }, LinearLayout.LayoutParams(0, dp(48), 1f))
        root.addView(bar, LinearLayout.LayoutParams(-1, dp(54)))
        root.addView(View(this), LinearLayout.LayoutParams(1, dp(12)))
    }

    @Suppress("DEPRECATION")
    private fun show(screen: String) {
        timer?.cancel()
        if (screen in listOf("Home", "Categories", "Leaderboard", "Profile")) {
            selectedTab = screen
        }
        current = screen
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(10))
            setBackgroundColor(pageColor)
        }
        window.statusBarColor = pageColor
        window.navigationBarColor = pageColor
        var flags = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        if (!darkMode) {
            flags = flags or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
            if (android.os.Build.VERSION.SDK_INT >= 26) flags = flags or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        }
        window.decorView.systemUiVisibility = flags
        root.setOnApplyWindowInsetsListener { v, insets ->
            v.setPadding(dp(16), dp(12) + insets.systemWindowInsetTop, dp(16), dp(10) + insets.systemWindowInsetBottom)
            insets
        }
        setContentView(root)
        root.requestApplyInsets()

        val noHeader = listOf("Splash", "Onboarding 1", "Onboarding 2", "Onboarding 3", "Login", "Sign Up", "Forgot Password", "Home")
        if (screen !in noHeader) addHeader(screen)

        val scroll = ScrollView(this).apply { isFillViewport = true; isVerticalScrollBarEnabled = false; clipToPadding = false }
        body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(3), dp(10), dp(3), dp(30))
        }
        scroll.addView(body)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        when (screen) {
            "AI Quiz Generator" -> aiQuizGenerator()
            "AI Study Assistant" -> aiStudyAssistant()
            "Splash" -> splash()
            "Onboarding 1", "Onboarding 2", "Onboarding 3" -> onboarding(screen)
            "Login" -> login()
            "Sign Up" -> signup()
            "Forgot Password" -> forgot()
            "Home" -> home()
            "Categories" -> showCategories()
            "Instructions" -> instructions()
            "Quiz" -> quiz()
            "Result" -> result()
            "Profile" -> profile()
            "Settings" -> settings()
            "Leaderboard" -> leaderboard()
            "History" -> history()
            "About App" -> about()
            "Analytics" -> analytics()
            "Achievements" -> achievements()
            "Smart Revision" -> smartRevision()
            "Bookmarks" -> bookmarks()
            "Review Answers" -> reviewAnswers()
            "Edit Profile" -> editProfile()
        }
        if (screen in listOf("Home", "Categories", "Leaderboard", "Profile")) addBottomNavigation()
    }

    private fun goBack() {
        when (current) {
            "AI Quiz Generator", "AI Study Assistant" -> show(selectedTab)
            "Splash" -> super.onBackPressed()
            "Onboarding 1" -> show("Splash")
            "Onboarding 2" -> show("Onboarding 1")
            "Onboarding 3" -> show("Onboarding 2")
            "Sign Up", "Forgot Password" -> show("Login")
            "Login" -> show("Splash")
            "Home" -> super.onBackPressed()
            "Categories", "Instructions" -> show("Home")
            "Quiz" -> {
                timer?.cancel()
                if (isDailyChallenge || isRandomQuiz) {
                    // Leaving a Daily Challenge or Random Quiz returns directly to Home.
                    // The quiz remains incomplete and can be opened again later.
                    isDailyChallenge = false
                    isRandomQuiz = false
                    specialQuizMode = false
                    isRevisionMode = false
                    quizQuestions = emptyList()
                    show("Home")
                } else {
                    show("Instructions")
                }
            }
            "Result" -> show("Home")
            "Settings", "History", "About App", "Analytics", "Achievements", "Smart Revision", "Bookmarks", "Review Answers", "Edit Profile" -> show(selectedTab)
            "Profile", "Leaderboard" -> show("Home")
            else -> show("Home")
        }
    }

    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        if (current == "Splash") super.onBackPressed() else goBack()
    }

    private fun addBottomNavigation() {
        val nav = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = rounded(cardColor, 18, if (darkMode) Color.rgb(49, 68, 94) else Color.rgb(226, 237, 246))
            elevation = dp(3).toFloat()
            setPadding(dp(3), dp(5), dp(3), dp(5))
        }
        listOf("⌂\nHome" to "Home", "▦\nExplore" to "Categories",
            "🏆\nRanks" to "Leaderboard", "●\nProfile" to "Profile").forEach { item ->
            nav.addView(TextView(this).apply {
                text = item.first
                textSize = 12f
                setTextColor(if (current == item.second) blue else secondaryColor)
                gravity = Gravity.CENTER
                setPadding(dp(3), dp(7), dp(3), dp(7))
                setOnClickListener { show(item.second) }
            }, LinearLayout.LayoutParams(0, dp(55), 1f))
        }
        root.addView(nav, LinearLayout.LayoutParams(-1, dp(58)))
    }

    // A scalable blue brain illustration drawn natively in Kotlin (no image file needed).
    private inner class BrainIllustration(context: android.content.Context) : View(context) {
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.rgb(35, 155, 226)
        }
        private val highlight = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 5f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            color = Color.rgb(174, 231, 255)
        }
        private val shade = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.rgb(8, 105, 185)
        }
        private val capPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.rgb(10, 66, 139)
        }
        private val gold = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 5f
            strokeCap = Paint.Cap.ROUND
            color = Color.rgb(244, 178, 55)
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val sx = width / 200f
            val sy = height / 170f
            canvas.save()
            canvas.scale(sx, sy)

            // Soft blue shadow under the brain.
            val shadow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(220, 241, 253)
                style = Paint.Style.FILL
            }
            canvas.drawOval(28f, 137f, 174f, 158f, shadow)

            // Main brain silhouette with two rounded hemispheres.
            val brain = Path().apply {
                moveTo(100f, 132f)
                cubicTo(84f, 143f, 70f, 135f, 66f, 124f)
                cubicTo(48f, 127f, 35f, 114f, 39f, 98f)
                cubicTo(24f, 87f, 31f, 68f, 44f, 62f)
                cubicTo(39f, 43f, 55f, 29f, 72f, 36f)
                cubicTo(83f, 20f, 105f, 25f, 108f, 41f)
                cubicTo(125f, 25f, 148f, 35f, 146f, 53f)
                cubicTo(166f, 56f, 174f, 76f, 161f, 89f)
                cubicTo(170f, 108f, 155f, 127f, 137f, 123f)
                cubicTo(128f, 139f, 111f, 141f, 100f, 132f)
                close()
            }
            canvas.drawPath(brain, fill)
            canvas.drawPath(brain, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 3f
                color = Color.rgb(16, 125, 203)
            })

            // Brain folds and central division.
            val folds = listOf(
                Path().apply { moveTo(96f, 43f); cubicTo(78f, 38f, 77f, 53f, 88f, 59f); cubicTo(98f, 64f, 91f, 75f, 79f, 72f) },
                Path().apply { moveTo(57f, 57f); cubicTo(47f, 65f, 54f, 76f, 65f, 75f); cubicTo(76f, 74f, 73f, 87f, 62f, 91f) },
                Path().apply { moveTo(47f, 96f); cubicTo(59f, 89f, 70f, 99f, 65f, 110f); cubicTo(62f, 117f, 70f, 122f, 78f, 119f) },
                Path().apply { moveTo(105f, 48f); cubicTo(117f, 39f, 130f, 47f, 124f, 59f); cubicTo(119f, 68f, 130f, 74f, 141f, 67f) },
                Path().apply { moveTo(151f, 69f); cubicTo(139f, 77f, 145f, 89f, 157f, 91f); cubicTo(166f, 94f, 159f, 106f, 148f, 105f) },
                Path().apply { moveTo(91f, 91f); cubicTo(80f, 101f, 91f, 113f, 102f, 106f); cubicTo(112f, 99f, 119f, 111f, 110f, 122f) },
                Path().apply { moveTo(119f, 82f); cubicTo(107f, 72f, 99f, 83f, 106f, 91f); cubicTo(115f, 100f, 130f, 91f, 135f, 101f) }
            )
            folds.forEach { canvas.drawPath(it, highlight) }
            val center = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(8, 105, 185); strokeWidth = 3f
                style = Paint.Style.STROKE; pathEffect = android.graphics.DashPathEffect(floatArrayOf(5f, 5f), 0f)
            }
            canvas.drawLine(101f, 40f, 101f, 130f, center)

            // Graduation cap and gold tassel.
            val cap = Path().apply {
                moveTo(48f, 29f); lineTo(99f, 8f); lineTo(153f, 29f)
                lineTo(101f, 49f); close()
            }
            canvas.drawPath(cap, capPaint)
            canvas.drawRoundRect(70f, 29f, 132f, 38f, 5f, 5f, shade)
            canvas.drawLine(151f, 29f, 154f, 60f, gold)
            canvas.drawCircle(154f, 62f, 4f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(244, 178, 55) })
            canvas.drawLine(154f, 62f, 154f, 79f, gold)
            canvas.restore()
        }
    }

    private fun addBrainIllustration(sizeDp: Int) {
        val brain = BrainIllustration(this)
        body.addView(brain, LinearLayout.LayoutParams(dp(sizeDp), dp((sizeDp * 0.85f).toInt())).apply {
            gravity = Gravity.CENTER
            bottomMargin = dp(8)
        })
    }

    private fun splash() {
        body.gravity = Gravity.CENTER
        addSpace(42)
        addBrainIllustration(174)
        addSpace(3)
        addText("AI QUIZ ZONE", 31f, blue, true)
        addText("Learn. Practice. Achieve.", 16f, secondaryColor)
        addSpace(30)
        addCard("Your Knowledge Journey", "Challenge yourself with quizzes across multiple subjects.")
        addSpace(16)
        addButton("Get Started") { show("Onboarding 1") }
        addSpace(3)
        val loginPrompt = TextView(this).apply {
            text = android.text.SpannableString("Already have an account?  Log In").apply {
                setSpan(android.text.style.ForegroundColorSpan(secondaryColor), 0, 24, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                setSpan(android.text.style.ForegroundColorSpan(blue), 26, length, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                setSpan(android.text.style.StyleSpan(Typeface.BOLD), 26, length, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            textSize = 15f
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(10), dp(8), dp(10))
            setOnClickListener { show("Login") }
        }
        body.addView(loginPrompt, LinearLayout.LayoutParams(-1, -2))
    }

    private fun onboarding(screen: String) {
        body.gravity = Gravity.CENTER
        val n = screen.last().digitToInt()
        val icons = listOf("🤖", "📚", "🏆")
        val titles = listOf("Welcome to AI Quiz Zone", "Explore Multiple Categories", "Challenge Yourself")
        val desc = listOf("Improve your knowledge through interactive quizzes.",
            "Explore Science, Technology, History, Math and more.",
            "Earn points, track your progress and improve every day.")
        addSpace(60)
        addText(icons[n - 1], 75f, mint, true)
        addSpace(15)
        addText(titles[n - 1], 25f, textColor, true)
        addText(desc[n - 1], 15f, secondaryColor)
        addSpace(25)
        addText(if (n == 1) "●  ○  ○" else if (n == 2) "○  ●  ○" else "○  ○  ●", 21f, blue, true)
        addSpace(25)
        addButton(if (n == 3) "Get Started" else "Next →") {
            if (n == 3) show("Login") else show("Onboarding ${n + 1}")
        }
        addButton("Skip", false) { show("Login") }
    }

    private fun accountExists() = prefs.getString("email", null) != null

    private fun showMessage(v: TextView, msg: String) {
        v.text = msg
        v.visibility = View.VISIBLE
        v.setTextColor(red)
    }

    private fun login() {
        body.gravity = Gravity.CENTER
        addSpace(15)
        addBrainIllustration(112)
        addText("Welcome Back!", 27f, textColor, true)
        addText("Login to continue your learning journey.", 14f, secondaryColor)
        addSpace(18)

        val email = addField("Email address", email = true)
        val password = addField("Password", password = true)
        val message = addText("", 13f, red, true).apply {
            visibility = View.GONE
        }

        addButton("Login") {
            val e = email.text.toString().trim().lowercase()
            val p = password.text.toString()

            when {
                e.isBlank() || p.isBlank() ->
                    showMessage(message, "Please enter email and password.")

                !validEmail(e) ->
                    showMessage(message, "Enter a valid email address.")

                else -> {
                    auth.signInWithEmailAndPassword(e, p)
                        .addOnCompleteListener { task ->
                            if (task.isSuccessful) {
                                val uid = auth.currentUser?.uid

                                if (uid != null) {
                                    db.collection("users")
                                        .document(uid)
                                        .get()
                                        .addOnSuccessListener { document ->
                                            userName = document.getString("name")
                                                ?: "Quiz Player"
                                            userEmail = e

                                            Toast.makeText(
                                                this,
                                                "Login successful!",
                                                Toast.LENGTH_SHORT
                                            ).show()

                                            show("Home")
                                        }
                                        .addOnFailureListener {
                                            userName = "Quiz Player"
                                            userEmail = e
                                            show("Home")
                                        }
                                }
                            } else {
                                val error = task.exception
                                val friendlyMessage = when {
                                    error is com.google.firebase.auth.FirebaseAuthInvalidUserException ->
                                        "No account found with this email. Please sign up first."
                                    error is com.google.firebase.auth.FirebaseAuthInvalidCredentialsException ->
                                        "Incorrect email or password. Please try again."
                                    error is com.google.firebase.auth.FirebaseAuthUserCollisionException ->
                                        "This email is already registered. Please log in."
                                    error is com.google.firebase.FirebaseNetworkException ->
                                        "Network problem. Please check your internet connection."
                                    else ->
                                        "Login failed. Please check your email and password, then try again."
                                }
                                showMessage(message, friendlyMessage)
                            }
                        }
                }
            }
        }
        val google = addButton("Continue with Google", false) {
            startGoogleSignIn()
        }

        google.setTextColor(textColor)
        google.background = rounded(
            Color.WHITE, 15, Color.rgb(220, 225, 232)
        )

        val googleIcon = resources.getDrawable(
            R.drawable.google_logo,
            theme
        )
        googleIcon.setBounds(0, dp(4), dp(24), dp(28))
        val googleText = SpannableString("  Continue with Google")

        googleText.setSpan(
            ImageSpan(googleIcon, ImageSpan.ALIGN_CENTER),
            0, 1,
            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        )
        googleText.setSpan(
            TextUpShiftSpan(dp(4)),
            2,
            googleText.length,
            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        )
        google.text = googleText
        google.gravity = android.view.Gravity.CENTER
        google.setPadding(0, 0, 0, dp(4))
        google.textAlignment = android.view.View.TEXT_ALIGNMENT_CENTER
        addButton("Forgot Password?", false) {
            show("Forgot Password")
        }

        addSpace(5)
        addText("Don't have an account?", 14f)

        addButton("Create New Account", false) {
            show("Sign Up")
        }
    }
    private fun firebaseAuthWithGoogle(idToken: String) {
        val credential = GoogleAuthProvider.getCredential(idToken, null)

        auth.signInWithCredential(credential)
            .addOnCompleteListener(this) { task ->
                if (task.isSuccessful) {
                    val user = auth.currentUser

                    if (user != null) {
                        val name = user.displayName ?: "Quiz Player"
                        val email = user.email ?: ""

                        val profile = hashMapOf(
                            "name" to name,
                            "email" to email
                        )

                        db.collection("users")
                            .document(user.uid)
                            .set(profile)
                            .addOnSuccessListener {
                                userName = name
                                userEmail = email

                                val isNewAccount = task.result.additionalUserInfo?.isNewUser == true
                                Toast.makeText(
                                    this,
                                    if (isNewAccount) "Google account created successfully!" else "Google login successful!",
                                    Toast.LENGTH_SHORT
                                ).show()

                                show("Home")
                            }
                            .addOnFailureListener {
                                Toast.makeText(
                                    this,
                                    "Profile save failed: ${it.message}",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                    }
                } else {
                    Toast.makeText(
                        this,
                        task.exception?.message ?: "Google Login Failed",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
    }
    override fun onActivityResult(
        requestCode: Int,
        resultCode: Int,
        data: android.content.Intent?
    ) {
        super.onActivityResult(requestCode, resultCode, data)

        if (requestCode == RC_CREATE_PDF) {
            if (resultCode == RESULT_OK && data?.data != null) {
                try {
                    contentResolver.openOutputStream(data.data!!)?.use { output ->
                        output.write(createResultPdfBytes(pendingPdfText))
                    } ?: throw Exception("Unable to open selected location")
                    Toast.makeText(this, "Quiz result PDF saved successfully.", Toast.LENGTH_LONG).show()
                } catch (e: Exception) {
                    Toast.makeText(this, "PDF save failed: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
            return
        }

        if (requestCode == RC_SIGN_IN) {
            val task = GoogleSignIn.getSignedInAccountFromIntent(data)

            try {
                val account = task.getResult(ApiException::class.java)
                val idToken = account.idToken

                if (idToken != null) {
                    firebaseAuthWithGoogle(idToken)
                } else {
                    Toast.makeText(
                        this,
                        "Google ID Token missing",
                        Toast.LENGTH_LONG
                    ).show()
                }

            } catch (e: ApiException) {
                Toast.makeText(
                    this,
                    "Google Sign-In failed: ${e.statusCode}",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }
    private fun signup() {
        body.gravity = Gravity.CENTER
        addText("👤", 55f, mint, true)
        addText("Create Account", 27f, textColor, true)
        addText("Join our learning community.", 14f, secondaryColor)
        addSpace(18)

        val name = addField("Full name")
        val email = addField("Email address", email = true)
        val password = addField("Password", password = true)
        val confirm = addField("Confirm password", password = true)

        val message = addText("", 13f, red, true).apply {
            visibility = View.GONE
        }

        addButton("Create Account") {
            val n = name.text.toString().trim()
            val e = email.text.toString().trim().lowercase()
            val p = password.text.toString()

            when {
                n.isBlank() ->
                    showMessage(message, "Please enter your name.")

                !validEmail(e) ->
                    showMessage(message, "Please enter a valid email.")

                p.length < 6 ->
                    showMessage(message, "Password must have at least 6 characters.")

                p != confirm.text.toString() ->
                    showMessage(message, "Passwords do not match.")

                else -> {
                    auth.createUserWithEmailAndPassword(e, p)
                        .addOnCompleteListener { task ->
                            if (task.isSuccessful) {
                                val uid = auth.currentUser?.uid

                                if (uid != null) {
                                    val profile = hashMapOf(
                                        "name" to n,
                                        "email" to e
                                    )

                                    db.collection("users")
                                        .document(uid)
                                        .set(profile)
                                        .addOnSuccessListener {
                                            userName = n
                                            userEmail = e

                                            Toast.makeText(
                                                this,
                                                "Account created successfully!",
                                                Toast.LENGTH_LONG
                                            ).show()

                                            show("Home")
                                        }
                                        .addOnFailureListener {
                                            Toast.makeText(
                                                this,
                                                "Profile save failed: ${it.message}",
                                                Toast.LENGTH_LONG
                                            ).show()
                                        }
                                }
                            } else {
                                Toast.makeText(
                                    this,
                                    task.exception?.message ?: "Signup failed.",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        }
                }
            }
        }

        addButton("Already have an account? Login", false) {
            show("Login")
        }
    }


    private fun forgot() {
        body.gravity = Gravity.CENTER

        addText("🔐", 55f, mint, true)
        addText("Reset Password", 25f, textColor, true)
        addText("Enter your registered email address.", 14f, secondaryColor)
        addSpace(18)

        val email = addField("Registered email", email = true)

        val message = addText("", 13f, red, true).apply {
            visibility = View.GONE
        }

        addButton("Send Reset Link") {
            val e = email.text.toString().trim().lowercase()

            when {
                !validEmail(e) -> {
                    showMessage(message, "Please enter a valid email.")
                }

                else -> {
                    auth.sendPasswordResetEmail(e)
                        .addOnCompleteListener { task ->
                            if (task.isSuccessful) {
                                Toast.makeText(
                                    this,
                                    "Password reset link sent to your email.",
                                    Toast.LENGTH_LONG
                                ).show()

                                show("Login")
                            } else {
                                showMessage(
                                    message,
                                    task.exception?.message ?: "Reset email failed."
                                )
                            }
                        }
                }
            }
        }

        addButton("Back to Login", false) {
            show("Login")
        }
    }

    private fun categoryIcon(c: String) = when (c) {
        "General Knowledge" -> "🌍"
        "Science" -> "🧪"
        "Technology" -> "💻"
        "History" -> "🏛️"
        "Sports" -> "🏆"
        else -> "🔢"
    }

    private fun home() {
        val uid = auth.currentUser?.uid

        if (uid == null) {
            addCard("Please Login", "Login to view your dashboard.", "🔐")
            return
        }

        // Load saved local data first (works offline)
        var h = try {
            JSONArray(prefs.getString("history", "[]") ?: "[]")
        } catch (_: Exception) {
            JSONArray()
        }

        val revisionItems = try {
            JSONArray(prefs.getString("wrong_questions", "[]") ?: "[]")
        } catch (_: Exception) {
            JSONArray()
        }

        val streak = prefs.getInt("daily_streak", 0)
        val dailyDone = prefs.getString("daily_completed", "") == todayKey()

        var correct = 0
        var total = 0
        var points = 0

        for (i in 0 until h.length()) {
            val item = h.optJSONObject(i) ?: continue
            correct += item.optInt("correct")
            total += item.optInt("total")
            points += item.optInt("score")
        }

        val accuracy = if (total > 0) correct * 100 / total else 0

        addText("👋 Welcome back,", 16f, secondaryColor)
        addText(userName, 27f, textColor, true)
        addText("Ready to test your knowledge today?", 14f, secondaryColor)

        addSpace(14)

        val stats = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }

        listOf(
            Triple("${h.length()}", "Quizzes", blue),
            Triple("$points", "Points", green),
            Triple("$accuracy%", "Accuracy", orange)
        ).forEach { item ->
            val box = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                background = rounded(cardColor, 15)
                setPadding(dp(5), dp(14), dp(5), dp(14))
            }

            box.addView(TextView(this).apply {
                text = item.first
                textSize = 21f
                setTypeface(null, Typeface.BOLD)
                setTextColor(item.third)
            })

            box.addView(TextView(this).apply {
                text = item.second
                textSize = 11f
                setTextColor(secondaryColor)
            })

            stats.addView(
                box,
                LinearLayout.LayoutParams(0, dp(76), 1f).apply {
                    marginEnd = dp(5)
                }
            )
        }

        body.addView(stats)
        addSpace(18)

        addCard(
            "Daily Challenge",
            if (dailyDone) "Completed today ✓ • Streak: $streak days"
            else "10 questions every day • Streak: $streak days",
            "🔥"
        ) { launchDailyChallenge() }

        addCard(
            "Random Quiz",
            "Practice a random category and difficulty.",
            "🎲"
        ) { launchRandomQuiz() }

        addCard(
            "AI Quiz Generator",
            "Generate new questions with Gemini AI. Internet required.",
            "🤖"
        ) { show("AI Quiz Generator") }

        addCard(
            "AI Study Assistant",
            "Ask AI questions. Internet required.",
            "🧑‍🏫"
        ) { show("AI Study Assistant") }

        addCard(
            "Performance Analytics",
            "View your saved quiz performance.",
            "📊"
        ) { show("Analytics") }

        addCard(
            "Smart Revision",
            "${revisionItems.length()} saved questions for revision.",
            "🧠"
        ) { show("Smart Revision") }

        addCard(
            "Saved Questions",
            "Open your bookmarked questions.",
            "🔖"
        ) { show("Bookmarks") }

        addText("Explore Categories", 21f, mint, true)

        categories.take(4).forEach { category ->
            addCard(
                category,
                "30 practice questions • 10 per difficulty",
                categoryIcon(category)
            ) {
                selectedCategory = category
                quizQuestions = emptyList()
                specialQuizMode = false
                isDailyChallenge = false
                show("Instructions")
            }
        }

        addButton("Explore All Categories", false) {
            show("Categories")
        }

        addCard(
            "Continue Learning",
            "View your saved quiz attempts.",
            "📚"
        ) { show("History") }

        addCard(
            "Achievements",
            "View your learning milestones.",
            "🏅"
        ) { show("Achievements") }

        addText(
            "Showing saved device data. Cloud refresh will be added next.",
            12f,
            secondaryColor
        )
    }

    private fun showCategories() {
        addText("Explore Subjects", 25f, textColor, true)
        addText("Choose your favorite category.", 14f, secondaryColor)
        addSpace(12)
        val search = addField("Search categories")
        val container = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        body.addView(container)
        fun render(query: String) {
            container.removeAllViews()
            categories.filter { it.contains(query, true) }.forEach { c ->
                val box = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    background = rounded(cardColor, 17)
                    setPadding(dp(17), dp(14), dp(17), dp(14))
                    setOnClickListener { selectedCategory = c; quizQuestions = emptyList(); specialQuizMode = false; isDailyChallenge = false; show("Instructions") }
                }
                box.addView(TextView(this).apply { text = "${categoryIcon(c)}   $c"; textSize = 17f; setTextColor(textColor); setTypeface(null, Typeface.BOLD) })
                box.addView(TextView(this).apply { text = "30 questions available • 10 per level"; textSize = 13f; setTextColor(secondaryColor); setPadding(0, dp(6), 0, 0) })
                container.addView(box, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) })
            }
            if (container.childCount == 0) container.addView(TextView(this).apply { text = "No categories found."; setTextColor(secondaryColor) })
        }
        render("")
        search.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { render(s.toString()) }
            override fun afterTextChanged(s: android.text.Editable?) {}
        })
    }

    private fun instructions() {
        addText("📝", 55f, mint, true)
        addText("Quiz Instructions", 25f, textColor, true)
        addText("Prepare yourself before starting.", 14f, secondaryColor)
        addSpace(10)
        addCard("10 Questions", "Each difficulty level contains 10 questions.", "📋")
        addCard("20 Seconds", "You have 20 seconds fr each question.", "⏱️")
        addCard("1 Point", "Every correct answer earns one point.", "⭐")
        addCard("Explanations", "Learn from the explanation after every answer.", "💡")
        addText("Selected Category", 16f, textColor, true)
        addText(selectedCategory, 19f, mint, true)
        addSpace(8)
        addText("Select Difficulty", 16f, textColor, true)
        listOf("Easy", "Medium", "Hard").forEach { level ->
            addButton(if (selectedDifficulty == level) "✓  $level" else level, selectedDifficulty == level) {
                selectedDifficulty = level
                quizQuestions = emptyList(); specialQuizMode = false; isDailyChallenge = false
                show("Instructions")
            }
        }
        val count = questionsForCategory().size
        addText("$count questions available at this level.", 13f, secondaryColor)
        addButton("Start Quiz") {
            if (count == 0) Toast.makeText(this, "No questions available.", Toast.LENGTH_SHORT).show()
            else startNewQuiz()
        }
    }

    private fun startNewQuiz() {
        if (!specialQuizMode || quizQuestions.isEmpty()) {
            quizQuestions = questionBank[selectedCategory]
                .orEmpty()
                .filter { it.difficulty == selectedDifficulty }
                .shuffled()

            specialQuizMode = false
            isDailyChallenge = false
            isRandomQuiz = false
            isRevisionMode = false
        }

        questionIndex = 0
        score = 0
        correctCount = 0
        wrongCount = 0
        totalTime = 0
        questionAnswered = false

        sessionReview = JSONArray()

        show("Quiz")
    }

    private fun quiz() {
        val questions = questionsForCategory()

        if (questionIndex >= questions.size) {
            show("Result")
            return
        }

        questionAnswered = false
        secondsLeft = 20

        val question = questions[questionIndex]
        val isMCQ = question.type == "MCQ"

        addText("$selectedCategory  •  $selectedDifficulty", 14f, mint, true)
        addText("QUESTION ${questionIndex + 1} / ${questions.size}", 17f, textColor, true)
        addText("⭐  Score: $score", 17f, green, true)

        val progress = ProgressBar(
            this,
            null,
            android.R.attr.progressBarStyleHorizontal
        ).apply {
            max = questions.size
            this.progress = questionIndex + 1
            progressTintList = ColorStateList.valueOf(blue)
        }

        body.addView(progress, LinearLayout.LayoutParams(-1, dp(9)))
        addSpace(12)

        if (isMCQ) {
            timerLabel = addText("⏱️  $secondsLeft seconds", 18f, orange, true)
        } else {
            addText(
                "Question Type: ${question.type.replace("_", " ")}",
                14f,
                blue,
                true
            )
            addText(
                "Maximum Marks: ${question.marks}",
                13f,
                secondaryColor
            )
        }

        addCard("Question ${questionIndex + 1}", question.question)

        val bookmarkButton = addButton(
            if (isBookmarked(question.question))
                "★  Remove Bookmark"
            else
                "☆  Bookmark Question",
            false
        ) { }

        bookmarkButton.setOnClickListener {
            toggleBookmark(question.question)

            bookmarkButton.text =
                if (isBookmarked(question.question))
                    "★  Remove Bookmark"
                else
                    "☆  Bookmark Question"
        }

        feedbackLabel = addText(
            if (isMCQ) "Choose the correct answer."
            else "Write your answer below and submit it.",
            14f,
            secondaryColor,
            true
        )

        feedbackLabel.background = rounded(cardColor, 13)

        val buttons = mutableListOf<Button>()

        if (isMCQ) {

            question.options.forEachIndexed { i, option ->

                buttons.add(
                    addButton("${'A' + i}.    $option", false) {
                        if (!questionAnswered) {
                            checkAnswer(i, question, buttons)
                        }
                    }
                )
            }

        } else {

            addSpace(10)

            addText(
                when (question.type) {
                    "SHORT" -> "Your Short Answer"
                    "LONG" -> "Your Detailed Answer"
                    "FILL_BLANK" -> "Enter the Missing Word"
                    else -> "Your Answer"
                },
                15f,
                textColor,
                true,
                Gravity.START
            )

            val answerField = android.widget.EditText(this).apply {
                hint = when (question.type) {
                    "SHORT" -> "Write your answer here..."
                    "LONG" -> "Write your detailed answer here..."
                    "FILL_BLANK" -> "Enter missing word..."
                    else -> "Write your answer..."
                }

                minLines = when (question.type) {
                    "LONG" -> 6
                    "SHORT" -> 3
                    else -> 2
                }

                maxLines = 12
                gravity = Gravity.TOP or Gravity.START
                setPadding(dp(14), dp(14), dp(14), dp(14))
                setTextColor(textColor)
                setHintTextColor(secondaryColor)
                textSize = 15f
                background = rounded(cardColor, 13)
                inputType =
                    android.text.InputType.TYPE_CLASS_TEXT or
                            android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                            android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            }

            body.addView(
                answerField,
                LinearLayout.LayoutParams(-1, dp(
                    when (question.type) {
                        "LONG" -> 180
                        "SHORT" -> 110
                        else -> 75
                    }
                ))
            )

            addSpace(12)

            lateinit var submitButton: Button

            submitButton = addButton("✓  Submit Answer") {
                if (!questionAnswered) {
                    submitWrittenAnswer(
                        question,
                        answerField,
                        submitButton
                    )
                }
            }

            nextButton = addButton("Next Question →") {
                nextQuestion()
            }

            nextButton.visibility = View.GONE
        }

        if (isMCQ) {

            nextButton = addButton("Next Question →") {
                nextQuestion()
            }

            nextButton.visibility = View.GONE

            timer = object : CountDownTimer(20000, 1000) {

                override fun onTick(ms: Long) {
                    secondsLeft = (ms / 1000).toInt()
                    totalTime++

                    timerLabel.text = "⏱️  $secondsLeft seconds"

                    if (secondsLeft <= 5) {
                        timerLabel.setTextColor(red)
                    }
                }

                override fun onFinish() {

                    if (current == "Quiz" && !questionAnswered) {

                        questionAnswered = true
                        wrongCount++

                        sessionReview.put(JSONObject().apply {
                            put("question", question.question)
                            put("type", question.type)
                            put("options", JSONArray(question.options))
                            put("correct", question.answer)
                            put("selected", -1)
                            put("correct_answer_text", question.options.getOrNull(question.answer) ?: "")
                            put("score", 0)
                            put("max_marks", question.marks)
                            put("explanation", question.explanation)
                        })

                        feedbackLabel.text =
                            "⏰ Time is up! Correct answer: ${question.options[question.answer]}\n\n${question.explanation}"

                        feedbackLabel.setTextColor(red)
                        nextButton.visibility = View.VISIBLE

                        buttons.forEachIndexed { i, button ->
                            button.isEnabled = false

                            if (i == question.answer) {
                                button.background = rounded(green, 15)
                                button.setTextColor(Color.WHITE)
                            }
                        }
                    }
                }
            }.start()
        }
    }

    private fun checkAnswer(
        index: Int,
        question: Question,
        buttons: List<Button>
    ) {
        questionAnswered = true
        timer?.cancel()

        val isCorrect = index == question.answer
        val correctText = question.options.getOrNull(question.answer)
            ?: "Not available"

        sessionReview.put(JSONObject().apply {
            put("question", question.question)
            put("type", "MCQ")
            put("options", JSONArray(question.options))
            put("correct", question.answer)
            put("selected", index)
            put("correct_answer_text", correctText)
            put("score", if (isCorrect) question.marks else 0)
            put("max_marks", question.marks)
            put("explanation", question.explanation)
        })

        if (isCorrect) {
            score += question.marks
            correctCount++

            feedbackLabel.text =
                "✓ Correct Answer!\n\n${question.explanation}"

            feedbackLabel.setTextColor(green)
        } else {
            wrongCount++

            feedbackLabel.text =
                "✕ Incorrect Answer\nCorrect answer: $correctText\n\n${question.explanation}"

            feedbackLabel.setTextColor(red)
        }

        buttons.forEachIndexed { i, button ->
            button.isEnabled = false

            when {
                i == question.answer -> {
                    button.background = rounded(green, 15)
                    button.setTextColor(Color.WHITE)
                }

                i == index -> {
                    button.background = rounded(red, 15)
                    button.setTextColor(Color.WHITE)
                }

                else -> button.alpha = 0.55f
            }
        }

        nextButton.visibility = View.VISIBLE
    }

    private fun nextQuestion() {
        timer?.cancel()
        questionIndex++
        if (questionIndex >= questionsForCategory().size) show("Result") else show("Quiz")
    }

    private fun prepareResultPdf(
        earnedMarks: Int,
        maximumMarks: Int,
        accuracy: Int,
        questionCount: Int,
        performance: String
    ) {
        val lines = mutableListOf<String>()
        lines.add("AI QUIZ ZONE - QUIZ RESULT")
        lines.add("Student: $userName")
        lines.add("Email: $userEmail")
        lines.add("Topic: $selectedCategory")
        lines.add("Date: ${SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()).format(Date())}")
        lines.add("")
        lines.add("SCORE: $earnedMarks / $maximumMarks")
        lines.add("ACCURACY: $accuracy%")
        lines.add("QUESTIONS: $questionCount")
        lines.add("CORRECT: $correctCount    INCORRECT: $wrongCount")
        lines.add("TIME: $totalTime seconds")
        lines.add("PERFORMANCE: $performance")
        lines.add("")
        lines.add("ANSWER REVIEW")
        lines.add("--------------------------------------------------")
        for (i in 0 until sessionReview.length()) {
            val item = sessionReview.optJSONObject(i) ?: continue
            lines.add("Q${i + 1}. ${item.optString("question")}")
            val options = item.optJSONArray("options")
            if (options != null) {
                for (j in 0 until options.length()) {
                    val prefix = if (j == item.optInt("correct", -1)) "[Correct] " else ""
                    lines.add("   ${prefix}${j + 1}. ${options.optString(j)}")
                }
            }
            lines.add("Correct answer: ${item.optString("correct_answer_text", "See model answer")}")
            lines.add("Your marks: ${item.optInt("score", 0)} / ${item.optInt("max_marks", 1)}")
            val explanation = item.optString("explanation", "")
            if (explanation.isNotBlank()) lines.add("Explanation: $explanation")
            val feedback = item.optString("feedback", "")
            if (feedback.isNotBlank()) lines.add("Feedback: $feedback")
            lines.add("")
        }
        pendingPdfText = lines.joinToString("\n")
        val intent = android.content.Intent(android.content.Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(android.content.Intent.CATEGORY_OPENABLE)
            type = "application/pdf"
            putExtra(android.content.Intent.EXTRA_TITLE, "AI_Quiz_Zone_Result_${SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())}.pdf")
        }
        startActivityForResult(intent, RC_CREATE_PDF)
    }

    private fun createResultPdfBytes(content: String): ByteArray {
        val document = PdfDocument()
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 10f
        }
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(8, 126, 186)
            textSize = 17f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val lines = content.lines().flatMap { line ->
            if (line.length <= 88) listOf(line) else line.chunked(88)
        }
        val perPage = 43
        var pageNumber = 1
        for (start in lines.indices step perPage) {
            val pageInfo = PdfDocument.PageInfo.Builder(595, 842, pageNumber).create()
            val page = document.startPage(pageInfo)
            val canvas = page.canvas
            canvas.drawText("AI QUIZ ZONE", 40f, 35f, titlePaint)
            var y = 62f
            lines.drop(start).take(perPage).forEachIndexed { index, line ->
                val isTitle = start == 0 && index == 0
                canvas.drawText(line.take(100), 40f, y, if (isTitle) titlePaint else paint)
                y += 17f
            }
            canvas.drawText("Page $pageNumber", 500f, 820f, paint)
            document.finishPage(page)
            pageNumber++
        }
        val output = java.io.ByteArrayOutputStream()
        document.writeTo(output)
        document.close()
        return output.toByteArray()
    }

    private fun result() {
        timer?.cancel()

        val questions = questionsForCategory()
        val total = questions.size
        val totalMarks = questions.sumOf { it.marks }
        val accuracy = if (totalMarks > 0) {
            score * 100 / totalMarks
        } else {
            0
        }

        body.gravity = Gravity.CENTER

        addSpace(12)
        addText("🏆", 72f, orange, true)
        addText("Quiz Completed!", 28f, textColor, true)
        addText("Great work, $userName!", 15f, secondaryColor)
        addSpace(12)

        addCard("YOUR SCORE", "$score / $totalMarks")
        addText("$accuracy%", 40f, mint, true)
        addText("Accuracy", 15f, secondaryColor)

        addCard("Correct Answers", "$correctCount questions", "✓")
        addCard("Incorrect / Partially Correct", "$wrongCount questions", "✕")
        addCard("Total Questions", "$total questions")
        addCard("Total Time", "$totalTime seconds", "⏱️")

        val performance = when {
            accuracy >= 80 -> "Excellent Performance! 🌟"
            accuracy >= 60 -> "Good Work! Keep improving."
            accuracy >= 40 -> "Nice Try! Practice more."
            else -> "Keep learning. You can improve!"
        }

        addCard("Performance", performance)

        saveAttempt()
        addButton("⬇  Download Result as PDF", false) {
            prepareResultPdf(score, totalMarks, accuracy, total, performance)
        }

        addButton("↻  Play Again") {
            if (selectedCategory.startsWith("AI:") && quizQuestions.isNotEmpty()) {
                specialQuizMode = true
            }
            startNewQuiz()
        }

        addButton("Review Answers", false) {
            show("Review Answers")
        }

        addButton("View Quiz History", false) {
            show("History")
        }

        addButton("View Analytics", false) {
            show("Analytics")
        }

        addButton("Back to Home", false) {
            show("Home")
        }
    }

    private fun profile() {
        val uid = auth.currentUser?.uid

        if (uid == null) {
            addCard("Please Login", "Login to view your profile.", "🔐")
            return
        }

        // Read saved data from local SharedPreferences
        val history = try {
            JSONArray(prefs.getString("history", "[]") ?: "[]")
        } catch (e: Exception) {
            JSONArray()
        }

        val revisionItems = try {
            JSONArray(prefs.getString("wrong_questions", "[]") ?: "[]")
        } catch (e: Exception) {
            JSONArray()
        }

        val currentStreak = prefs.getInt("daily_streak", 0)
        val bestStreak = prefs.getInt("daily_best_streak", 0)

        var correct = 0
        var total = 0
        var points = 0

        for (i in 0 until history.length()) {
            val quiz = history.optJSONObject(i) ?: continue

            correct += quiz.optInt("correct", 0)
            total += quiz.optInt("total", 0)
            points += quiz.optInt("score", 0)
        }

        val accuracy = if (total > 0) {
            correct * 100 / total
        } else {
            0
        }

        // Render Profile using local data
        body.removeAllViews()
        body.gravity = Gravity.CENTER

        addText("👤", 65f, mint, true)
        addText(userName, 25f, textColor, true)
        addText(userEmail, 14f, secondaryColor)

        addSpace(12)

        addCard("Total Points", "$points points", "⭐")
        addCard("Quizzes Completed", "${history.length()} quizzes", "📚")
        addCard("Accuracy", "$accuracy%", "🎯")

        addText("Achievements", 21f, mint, true)

        addCard(
            "Achievement Collection",
            "View all unlocked and upcoming badges.",
            "🏅"
        ) {
            show("Achievements")
        }

        addCard(
            "Daily Streak",
            "Current: $currentStreak days • Best: $bestStreak days",
            "🔥"
        )

        addCard(
            "Smart Revision",
            "${revisionItems.length()} questions in your revision list.",
            "🧠"
        ) {
            show("Smart Revision")
        }

        addButton("Edit Profile", false) {
            show("Edit Profile")
        }

        addButton("Performance Analytics", false) {
            show("Analytics")
        }

        addButton("Smart Revision", false) {
            show("Smart Revision")
        }

        addButton("Achievement Badges", false) {
            show("Achievements")
        }

        addButton("Saved Questions", false) {
            show("Bookmarks")
        }

        addButton("Review Last Quiz", false) {
            show("Review Answers")
        }

        addButton("Quiz History", false) {
            show("History")
        }

        addButton("Settings", false) {
            show("Settings")
        }

        addButton("About App", false) {
            show("About App")
        }

        addButton("Logout", false) {
            auth.signOut()

            GoogleSignIn.getClient(
                this,
                GoogleSignInOptions.DEFAULT_SIGN_IN
            ).signOut()

            userName = "Quiz Player"
            userEmail = ""

            Toast.makeText(
                this,
                "Logged out successfully!",
                Toast.LENGTH_SHORT
            ).show()

            show("Login")
        }
    }

    private fun smartRevision() {

        fun renderRevision(saved: JSONArray) {
            body.removeAllViews()

            addText("🧠", 50f, mint, true)
            addText("Smart Revision", 25f, textColor, true)
            addText(
                "Questions you answered incorrectly or partially correctly are collected here.",
                13f,
                secondaryColor
            )

            addCard(
                "Questions to Revise",
                "${saved.length()} saved question(s)",
                "📚"
            )

            if (saved.length() == 0) {
                addCard(
                    "All caught up!",
                    "No wrong answers are waiting. Complete a quiz and any mistakes will appear here automatically.",
                    "🎉"
                )
                return
            }

            addButton("Start Smart Revision (${saved.length()} questions)") {
                launchSmartRevision()
            }

            for (i in 0 until saved.length()) {
                val item = saved.optJSONObject(i) ?: continue

                val question = item.optString("question")
                val type = item.optString("type", "MCQ")
                val correctAnswer = item.optString(
                    "correct_answer_text",
                    "Not available"
                )
                val marks = item.optInt("score", 0)
                val maxMarks = item.optInt("max_marks", 1)

                addCard(
                    "Question ${i + 1} • $type",
                    "$question\n\nCorrect answer: $correctAnswer\nPrevious marks: $marks / $maxMarks",
                    "🔁"
                )
            }

            addButton("Clear Revision List", false) {

                // First clear local data
                prefs.edit()
                    .putString("wrong_questions", "[]")
                    .apply()

                Toast.makeText(
                    this,
                    "Revision list cleared.",
                    Toast.LENGTH_SHORT
                ).show()

                // Refresh screen immediately
                show("Smart Revision")

                // Sync with Firebase when internet is available
                val uid = auth.currentUser?.uid

                if (uid != null) {
                    db.collection("users")
                        .document(uid)
                        .collection("revisionBank")
                        .document("data")
                        .set(
                            mapOf(
                                "items" to "[]",
                                "updatedAt" to System.currentTimeMillis()
                            )
                        )
                        .addOnFailureListener {
                            Toast.makeText(
                                this,
                                "Saved locally. Cloud sync will retry when available.",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                }
            }
        }

        // Load local revision questions first
        val localSaved = try {
            JSONArray(prefs.getString("wrong_questions", "[]") ?: "[]")
        } catch (_: Exception) {
            JSONArray()
        }

        renderRevision(localSaved)

        // Refresh from Firebase if user is logged in
        val uid = auth.currentUser?.uid ?: return

        db.collection("users")
            .document(uid)
            .collection("revisionBank")
            .document("data")
            .get()
            .addOnSuccessListener { document ->

                if (current != "Smart Revision") return@addOnSuccessListener

                val cloudSaved = try {
                    JSONArray(document.getString("items") ?: "[]")
                } catch (_: Exception) {
                    JSONArray()
                }

                prefs.edit()
                    .putString("wrong_questions", cloudSaved.toString())
                    .apply()

                renderRevision(cloudSaved)
            }
            .addOnFailureListener {
                // Local data remains visible if internet is unavailable.
            }
    }

    private fun analytics() {
        var h = historyData()
        var currentStreak = currentDailyStreak()
        var bestStreak = bestDailyStreak()
        var revisionItems = revisionData()

        fun renderAnalytics() {
            var correct = 0
            var total = 0
            var points = 0
            var totalMarks = 0

            for (i in 0 until h.length()) {
                val item = h.optJSONObject(i) ?: continue
                correct += item.optInt("correct")
                total += item.optInt("total")
                points += item.optInt("score")
                totalMarks += item.optInt("totalMarks", item.optInt("total"))
            }

            val accuracy = if (totalMarks > 0) points * 100 / totalMarks else 0
            body.removeAllViews()
            addText("📊", 48f, mint, true)
            addText("Performance Analytics", 24f, textColor, true)
            addText("Your progress is calculated from saved quiz attempts.", 13f, secondaryColor)
            addCard("Total Quizzes", h.length().toString(), "📝")
            addCard("Total Points", "$points / $totalMarks", "⭐")
            addCard("Overall Accuracy", "$accuracy%", "🎯")
            addCard("Fully Correct Answers", "$correct / $total", "✓")
            addCard("Daily Challenge Streak", "$currentStreak days • Best: $bestStreak days", "🔥")
            addCard("Questions Waiting for Revision", revisionItems.length().toString(), "🧠")
            addText("Category-wise Performance", 19f, mint, true, Gravity.START)

            val categoryAccuracy = mutableListOf<Pair<String, Int>>()
            categories.forEach { category ->
                var categoryPoints = 0
                var categoryMarks = 0
                for (i in 0 until h.length()) {
                    val item = h.optJSONObject(i) ?: continue
                    if (item.optString("category") == category) {
                        categoryPoints += item.optInt("score")
                        categoryMarks += item.optInt("totalMarks", item.optInt("total"))
                    }
                }
                val percent = if (categoryMarks > 0) categoryPoints * 100 / categoryMarks else 0
                addText("$category • $percent% ($categoryPoints/$categoryMarks)", 13f, textColor, true, Gravity.START)
                val bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
                    max = 100
                    progress = percent.coerceIn(0, 100)
                    progressTintList = ColorStateList.valueOf(blue)
                }
                body.addView(bar, LinearLayout.LayoutParams(-1, dp(10)).apply { bottomMargin = dp(13) })
                if (categoryMarks > 0) categoryAccuracy.add(category to percent)
            }

            val weakest = categoryAccuracy.minByOrNull { it.second }
            if (weakest != null) {
                addCard("Focus Area", "${weakest.first} • ${weakest.second}% accuracy. Practice this category to improve.", "💡")
            }
            if (h.length() == 0) {
                addCard("No data yet", "Complete quizzes to build your performance analytics.", "📈")
            }
        }

        // Render local data immediately; no network is required for this screen.
        renderAnalytics()

        val uid = auth.currentUser?.uid ?: return
        val userRef = db.collection("users").document(uid)
        userRef.collection("quizHistory").get().addOnSuccessListener { history ->
            userRef.collection("dailyStats").document("streak").get().addOnSuccessListener { streakDoc ->
                userRef.collection("revisionBank").document("data").get().addOnSuccessListener { revisionDoc ->
                    val cloudHistory = JSONArray()
                    for (doc in history.documents) {
                        cloudHistory.put(JSONObject().apply {
                            put("category", doc.getString("category") ?: "General")
                            put("score", (doc.getLong("score") ?: 0L).toInt())
                            put("total", (doc.getLong("total") ?: 0L).toInt())
                            put("correct", (doc.getLong("correct") ?: 0L).toInt())
                            put("totalMarks", (doc.getLong("totalMarks") ?: doc.getLong("total") ?: 0L).toInt())
                        })
                    }
                    val cloudRevision = try { JSONArray(revisionDoc.getString("items") ?: "[]") } catch (_: Exception) { JSONArray() }
                    val cloudCurrent = (streakDoc.getLong("currentStreak") ?: 0L).toInt()
                    val cloudBest = (streakDoc.getLong("bestStreak") ?: 0L).toInt()
                    prefs.edit()
                        .putString("history", cloudHistory.toString())
                        .putString("wrong_questions", cloudRevision.toString())
                        .putInt("daily_streak", cloudCurrent)
                        .putInt("daily_best_streak", cloudBest)
                        .apply()

                    if (current == "Analytics") {
                        h = cloudHistory
                        currentStreak = cloudCurrent
                        bestStreak = cloudBest
                        revisionItems = cloudRevision
                        renderAnalytics()
                    }
                }
            }
        }
    }

    private fun bookmarks() {

        val uid = auth.currentUser?.uid

        if (uid == null) {
            addText("🔖", 48f, mint, true)
            addText("Bookmarked Questions", 24f, textColor, true)
            addCard("Please Login", "Login to view your bookmarks.", "🔐")
            return
        }

        // Render bookmarks from local storage
        fun renderBookmarks(questions: JSONArray) {

            body.removeAllViews()

            addText("🔖", 48f, mint, true)
            addText("Bookmarked Questions", 24f, textColor, true)
            addText(
                "${questions.length()} saved questions",
                13f,
                secondaryColor
            )
            addSpace(10)

            if (questions.length() == 0) {
                addCard(
                    "No bookmarks yet",
                    "During a quiz, tap Bookmark Question to save it here.",
                    "☆"
                )
            }

            for (i in 0 until questions.length()) {

                val question = questions.optString(i)

                addCard(
                    "Saved Question ${i + 1}",
                    question,
                    "🔖"
                ) {
                    android.app.AlertDialog.Builder(this)
                        .setTitle("Bookmarked Question")
                        .setMessage(question)
                        .setPositiveButton("Remove") { _, _ ->

                            // toggleBookmark removes it locally first, then syncs with Firestore.
                            toggleBookmark(question)
                            val updatedQuestions = bookmarkData()
                            renderBookmarks(updatedQuestions)
                        }
                        .setNegativeButton("Close", null)
                        .show()
                }

                addSpace(8)
            }
        }

        // Read saved bookmarks from device
        val savedQuestions = try {
            JSONArray(prefs.getString("bookmarks", "[]") ?: "[]")
        } catch (e: Exception) {
            JSONArray()
        }

        // Show local bookmarks immediately
        renderBookmarks(savedQuestions)

        // Refresh from Firestore only when server is reachable
        db.collection("users")
            .document(uid)
            .collection("bookmarks")
            .get(com.google.firebase.firestore.Source.SERVER)
            .addOnSuccessListener { snapshot ->

                val questions = JSONArray()
                val uniqueQuestions = LinkedHashSet<String>()

                for (doc in snapshot.documents) {
                    val question = doc.getString("question") ?: ""

                    if (question.isNotBlank()) {
                        uniqueQuestions.add(question)
                    }
                }

                uniqueQuestions.forEach {
                    questions.put(it)
                }

                // Save latest cloud data locally
                prefs.edit()
                    .putString("bookmarks", questions.toString())
                    .apply()

                if (current == "Bookmarks") {
                    renderBookmarks(questions)
                }
            }
            .addOnFailureListener {
                // Keep local bookmarks visible when offline
            }
    }

    private fun reviewAnswers() {
        val a = try {
            JSONArray(prefs.getString("last_review", "[]"))
        } catch (_: Exception) {
            JSONArray()
        }

        addText("🧾", 48f, mint, true)
        addText("Review Answers", 24f, textColor, true)
        addText(
            "Review the questions from your most recent quiz.",
            13f,
            secondaryColor
        )

        if (a.length() == 0) {
            addCard(
                "No review available",
                "Complete a quiz first, then return here to review your answers.",
                "📝"
            )
            return
        }

        for (i in 0 until a.length()) {
            val item = a.optJSONObject(i) ?: continue

            val question = item.optString("question")
            val type = item.optString("type", "MCQ")
            val options = item.optJSONArray("options") ?: JSONArray()

            val correctIndex = item.optInt("correct", -1)
            val selectedValue = item.opt("selected")

            val correctText: String
            val selectedText: String
            val status: String
            val icon: String
            val marksText: String
            val feedback: String

            if (type == "MCQ" || type.isEmpty()) {
                correctText = if (correctIndex in 0 until options.length()) {
                    options.optString(correctIndex)
                } else {
                    "Not available"
                }

                val selectedIndex = if (selectedValue is Number) {
                    selectedValue.toInt()
                } else {
                    -1
                }

                selectedText = if (selectedIndex in 0 until options.length()) {
                    options.optString(selectedIndex)
                } else {
                    "Not answered (time expired)"
                }

                val awarded = item.optInt(
                    "score",
                    if (selectedIndex == correctIndex) 1 else 0
                )
                val maximum = item.optInt("max_marks", 1)

                val isCorrect = awarded >= maximum
                status = if (isCorrect) "✓ Correct" else "✕ Incorrect / Unanswered"
                icon = if (isCorrect) "✓" else "✕"
                marksText = "Marks: $awarded / $maximum"
                feedback = item.optString("explanation")

            } else {
                correctText = item.optString(
                    "correct_answer_text",
                    "Not available"
                )

                selectedText = selectedValue?.toString()
                    ?: "Not answered"

                val awarded = item.optInt("score", 0)
                val maximum = item.optInt("max_marks", 1)

                val isCorrect = awarded >= maximum
                status = if (isCorrect) "✓ Correct" else "✕ Partially Correct / Incorrect"
                icon = if (isCorrect) "✓" else "✕"
                marksText = "Marks: $awarded / $maximum"
                feedback = item.optString("feedback")
            }

            val details = buildString {
                append("Type: $type\n\n")
                append("$question\n\n")
                append("Your answer: $selectedText\n\n")
                append("Correct answer: $correctText\n\n")
                append("$marksText\n\n")
                append("Explanation / Feedback: $feedback")
            }

            addCard(
                "Question ${i + 1}  •  $status",
                details,
                icon
            )
        }
    }

    private fun editProfile() {
        addText("✏️", 48f, mint, true)
        addText("Edit Profile", 24f, textColor, true)

        val name = addField("Full name").apply {
            setText(userName)
        }

        val email = addField("Email address", email = true).apply {
            setText(userEmail)
            isEnabled = false
        }

        val message = addText("", 13f, red, true).apply {
            visibility = View.GONE
        }

        addButton("Save Changes") {
            val n = name.text.toString().trim()
            val e = email.text.toString().trim().lowercase()

            when {
                n.isBlank() -> {
                    showMessage(message, "Name cannot be empty.")
                }

                !validEmail(e) -> {
                    showMessage(message, "Invalid email address.")
                }

                auth.currentUser == null -> {
                    showMessage(message, "Please login again.")
                }

                else -> {
                    val uid = auth.currentUser!!.uid

                    db.collection("users")
                        .document(uid)
                        .set(
                            mapOf(
                                "name" to n,
                                "email" to e,
                                "updatedAt" to System.currentTimeMillis()
                            ),
                            com.google.firebase.firestore.SetOptions.merge()
                        )
                        .addOnSuccessListener {
                            userName = n
                            userEmail = e

                            prefs.edit()
                                .putString("name", n)
                                .putString("email", e)
                                .apply()

                            Toast.makeText(
                                this,
                                "Profile updated successfully!",
                                Toast.LENGTH_SHORT
                            ).show()

                            show("Profile")
                        }
                        .addOnFailureListener { error ->
                            showMessage(
                                message,
                                "Profile update failed: ${error.message}"
                            )
                        }
                }
            }
        }
    }

    private fun settings() {
        addText("⚙️", 45f, mint, true)
        addText("App Settings", 24f, textColor, true)
        addText("Personalize your experience.", 14f, secondaryColor)
        addSpace(12)
        val dark = Switch(this).apply {
            text = "Dark Mode"
            setTextColor(textColor)
            isChecked = darkMode
            setOnCheckedChangeListener { _, value -> darkMode = value; saveSettings(); show("Settings") }
        }
        body.addView(dark)
        val notifications = Switch(this).apply {
            text = "Notifications"
            setTextColor(textColor)
            isChecked = notificationsOn
            setOnCheckedChangeListener { _, value -> notificationsOn = value; saveSettings() }
        }
        body.addView(notifications)
        val sound = Switch(this).apply {
            text = "Sound Effects"
            setTextColor(textColor)
            isChecked = soundOn
            setOnCheckedChangeListener { _, value -> soundOn = value; saveSettings() }
        }
        body.addView(sound)
        addSpace(15)
        addCard("Language", "English", "🌐")
        addCard("Storage", "Local device storage", "💾")
        addCard("Privacy", "Your quiz data stays on this device.", "🔒")
        addButton("Clear Quiz History", false) {
            android.app.AlertDialog.Builder(this).setTitle("Clear History?")
                .setMessage("All saved quiz attempts will be deleted.")
                .setPositiveButton("Clear") { _, _ ->
                    prefs.edit().putString("history", "[]").apply()
                    Toast.makeText(this, "History cleared", Toast.LENGTH_SHORT).show()
                    show("Settings")
                }.setNegativeButton("Cancel", null).show()
        }
        addButton("About App", false) { show("About App") }
    }

    private fun renderLeaderboard(players: JSONArray) {

        body.removeAllViews()

        addText("🏆", 55f, orange, true)
        addText("Leaderboard", 25f, textColor, true)
        addText(
            "Top players by total accumulated points.",
            14f,
            secondaryColor
        )
        addSpace(12)

        if (players.length() == 0) {
            addText(
                "No saved leaderboard data yet. Connect to the internet to load players.",
                14f,
                secondaryColor
            )
            return
        }

        val uid = auth.currentUser?.uid

        for (index in 0 until players.length()) {

            val player = players.optJSONObject(index) ?: continue

            val playerName = player.optString("name", "Player")
            val playerId = player.optString("id", "")
            val points = player.optLong("totalPoints", 0L)

            val medal = when (index) {
                0 -> "🥇"
                1 -> "🥈"
                2 -> "🥉"
                else -> "${index + 1}."
            }

            val you = if (playerId == uid) " (You)" else ""

            addCard(
                "$medal  $playerName$you",
                "$points points"
            )
        }
    }

    private fun leaderboard() {

        addText("🏆", 55f, orange, true)
        addText("Leaderboard", 25f, textColor, true)
        addText(
            "Top players by total accumulated points.",
            14f,
            secondaryColor
        )
        addSpace(12)

        val uid = auth.currentUser?.uid

        if (uid == null) {
            addText(
                "Please login to view the leaderboard.",
                14f,
                red
            )
            return
        }

        // Read locally saved leaderboard first
        val cachedPlayers = try {
            JSONArray(
                prefs.getString("leaderboard_cache", "[]") ?: "[]"
            )
        } catch (_: Exception) {
            JSONArray()
        }

        renderLeaderboard(cachedPlayers)

        // Refresh leaderboard from Firebase
        db.collection("leaderboard")
            .orderBy(
                "totalPoints",
                com.google.firebase.firestore.Query.Direction.DESCENDING
            )
            .limit(50)
            .get()
            .addOnSuccessListener { snapshot ->

                if (current != "Leaderboard") {
                    return@addOnSuccessListener
                }

                val updatedPlayers = JSONArray()

                for (document in snapshot.documents) {

                    val player = JSONObject()

                    player.put("id", document.id)
                    player.put(
                        "name",
                        document.getString("name") ?: "Player"
                    )
                    player.put(
                        "totalPoints",
                        document.getLong("totalPoints") ?: 0L
                    )

                    updatedPlayers.put(player)
                }

                // Save latest leaderboard locally
                prefs.edit()
                    .putString(
                        "leaderboard_cache",
                        updatedPlayers.toString()
                    )
                    .apply()

                renderLeaderboard(updatedPlayers)

                if (snapshot.isEmpty) {
                    addText(
                        "No players have completed a quiz yet.",
                        14f,
                        secondaryColor
                    )
                }
            }
            .addOnFailureListener { error ->

                if (current != "Leaderboard") {
                    return@addOnFailureListener
                }

                // Keep showing cached data if available
                if (cachedPlayers.length() == 0) {
                    body.removeAllViews()

                    addText("🏆", 55f, orange, true)
                    addText("Leaderboard", 25f, textColor, true)

                    addText(
                        "No saved leaderboard data available. ${error.message ?: "Please connect to the internet."}",
                        13f,
                        secondaryColor
                    )
                }
            }
    }

    private fun history() {

        val uid = auth.currentUser?.uid

        if (uid == null) {
            addText("📚", 50f, mint, true)
            addText("Quiz History", 24f, textColor, true)
            addCard(
                "Please Login",
                "Login to view your quiz history.",
                "🔐"
            )
            return
        }

        // Display history from local storage first
        fun renderHistory(h: JSONArray) {

            body.removeAllViews()

            addText("📚", 50f, mint, true)
            addText("Quiz History", 24f, textColor, true)
            addText("${h.length()} quiz attempts found", 14f, secondaryColor)
            addSpace(12)

            if (h.length() == 0) {
                addCard(
                    "No Quiz History",
                    "Complete a quiz to see your results here.",
                    "📝"
                )
            } else {
                for (i in 0 until h.length()) {

                    val item = h.optJSONObject(i) ?: continue

                    addCard(
                        "${item.optString("category")} - ${item.optString("difficulty")}",
                        "Score: ${item.optInt("score")}/${item.optInt("totalMarks")}\n" +
                                "Correct: ${item.optInt("correct")} | Wrong: ${item.optInt("wrong")}\n" +
                                item.optString("date"),
                        "🏆"
                    )

                    addSpace(8)
                }
            }
        }

        // Load previously saved history
        val savedHistory = try {
            JSONArray(prefs.getString("history", "[]") ?: "[]")
        } catch (e: Exception) {
            JSONArray()
        }

        // Show local history immediately
        renderHistory(savedHistory)

        // Refresh history from Firestore
        db.collection("users")
            .document(uid)
            .collection("quizHistory")
            .orderBy("date", Query.Direction.DESCENDING)
            .get()
            .addOnSuccessListener { snapshot ->

                val h = JSONArray()

                for (doc in snapshot.documents) {

                    val item = JSONObject()

                    item.put("category", doc.getString("category") ?: "")
                    item.put("difficulty", doc.getString("difficulty") ?: "")

                    val score =
                        (doc.getLong("score") ?: 0L).toInt()

                    val totalMarks =
                        (doc.getLong("totalMarks")
                            ?: doc.getLong("total")
                            ?: 0L).toInt()

                    item.put("score", score)
                    item.put("total", (doc.getLong("total") ?: 0L).toInt())
                    item.put("totalMarks", totalMarks)
                    item.put("correct", (doc.getLong("correct") ?: 0L).toInt())
                    item.put("wrong", (doc.getLong("wrong") ?: 0L).toInt())

                    val timestamp = doc.getLong("date") ?: 0L

                    item.put(
                        "date",
                        if (timestamp > 0L) {
                            SimpleDateFormat(
                                "dd MMM yyyy, hh:mm a",
                                Locale.getDefault()
                            ).format(Date(timestamp))
                        } else {
                            "Date unavailable"
                        }
                    )

                    h.put(item)
                }

                // Save latest cloud history locally
                prefs.edit()
                    .putString("history", h.toString())
                    .apply()

                // Update screen only if user is still on History
                if (current == "History") {
                    renderHistory(h)
                }
            }
            .addOnFailureListener {
                // Keep showing local history if internet is unavailable
            }
    }

    private fun aiStudyAssistant() {
        body.gravity = Gravity.CENTER_HORIZONTAL
        addText("🧑‍🏫", 54f, mint, true)
        addText("AI Study Assistant", 25f, textColor, true)
        addText("Ask Gemini to explain a topic in easy language.", 14f, secondaryColor)
        addSpace(16)
        addText("Study topic", 15f, textColor, true, Gravity.START)
        val topicField = addField("Example: Operating System")
        addSpace(10)
        addText("What do you want to understand?", 15f, textColor, true, Gravity.START)
        val questionField = addField("Explain process, thread, and their difference")
        questionField.setSingleLine(false)
        questionField.minLines = 3
        questionField.maxLines = 5
        questionField.gravity = Gravity.TOP or Gravity.START
        addSpace(12)
        val answer = addText("Your AI explanation will appear here.", 14f, secondaryColor, false, Gravity.START)
        answer.setPadding(dp(12), dp(12), dp(12), dp(12))
        answer.background = rounded(cardColor, 14)
        val progress = ProgressBar(this).apply { visibility = View.GONE; isIndeterminate = true }
        body.addView(progress, LinearLayout.LayoutParams(dp(42), dp(42)).apply { gravity = Gravity.CENTER })
        lateinit var askButton: Button
        askButton = addButton("✨ Ask AI Assistant") {
            val topic = topicField.text.toString().trim()
            val question = questionField.text.toString().trim()
            if (topic.length < 2 || question.length < 3) {
                answer.text = "Please enter a topic and a question first."
                answer.setTextColor(red)
            } else {
                askButton.isEnabled = false
                progress.visibility = View.VISIBLE
                answer.text = "Gemini is preparing your explanation..."
                answer.setTextColor(blue)
                Thread {
                    var connection: HttpURLConnection? = null
                    try {
                        connection = (URL("$BASE_URL/study-assistant").openConnection() as HttpURLConnection).apply {
                            requestMethod = "POST"
                            connectTimeout = 15000
                            readTimeout = 120000
                            doOutput = true
                            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                        }
                        val request = JSONObject().apply {
                            put("topic", topic)
                            put("question", question)
                            put("student_level", "beginner")
                        }
                        OutputStreamWriter(connection.outputStream, Charsets.UTF_8).use { it.write(request.toString()) }
                        val code = connection.responseCode
                        val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                        val responseText = BufferedReader(InputStreamReader(stream)).use { it.readText() }
                        if (code !in 200..299) throw Exception("Server error $code: $responseText")
                        val response = JSONObject(responseText)
                        val explanation = response.optString("answer", response.optString("response", "No answer received."))
                        runOnUiThread {
                            answer.text = explanation
                            answer.setTextColor(textColor)
                            progress.visibility = View.GONE
                            askButton.isEnabled = true
                        }
                    } catch (e: Exception) {
                        runOnUiThread {
                            answer.text = "Could not get an AI response. ${e.message ?: "Please try again."}"
                            answer.setTextColor(red)
                            progress.visibility = View.GONE
                            askButton.isEnabled = true
                        }
                    } finally {
                        connection?.disconnect()
                    }
                }.start()
            }
        }
        addText("Tip: Ask for examples, summaries, definitions, or step-by-step explanations.", 12f, secondaryColor)
    }

    private fun aiQuizGenerator() {
        body.gravity = Gravity.CENTER_HORIZONTAL

        addText("🤖", 55f, mint, true)
        addText("AI Quiz Generator", 26f, textColor, true)
        addText("Create your own quiz using Gemini AI.", 14f, secondaryColor)

        addSpace(18)

        addText("Enter Quiz Topic", 15f, textColor, true, Gravity.START)
        val topicField = addField("Example: Artificial Intelligence")

        addSpace(12)

        addText("Select Difficulty", 15f, textColor, true, Gravity.START)

        val difficultySpinner = Spinner(this)
        val difficulties = listOf("Easy", "Medium", "Hard")

        difficultySpinner.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            difficulties
        )

        body.addView(
            difficultySpinner,
            LinearLayout.LayoutParams(-1, dp(50))
        )

        addSpace(12)

        addText("Select Question Type", 15f, textColor, true, Gravity.START)

        val typeSpinner = Spinner(this)

        val questionTypes = listOf(
            "MCQ",
            "Short Questions",
            "Long Questions",
            "Fill in the Blanks",
            "Mixed Questions"
        )

        typeSpinner.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            questionTypes
        )

        body.addView(
            typeSpinner,
            LinearLayout.LayoutParams(-1, dp(50))
        )

        addSpace(12)

        addText("Number of Questions (1–100)", 15f, textColor, true, Gravity.START)

        val countField = addField("Enter number of questions")
        countField.inputType = android.text.InputType.TYPE_CLASS_NUMBER

        addSpace(15)

        val message = addText("", 13f, secondaryColor, true)

        val progress = ProgressBar(this).apply {
            visibility = View.GONE
            isIndeterminate = true
        }

        body.addView(
            progress,
            LinearLayout.LayoutParams(dp(45), dp(45)).apply {
                gravity = Gravity.CENTER
            }
        )

        lateinit var generateButton: Button

        generateButton = addButton("✨ Generate AI Quiz") {

            val topic = topicField.text.toString().trim()
            val difficulty = difficultySpinner.selectedItem.toString()
            val number = countField.text.toString().trim().toIntOrNull()

            val questionType = when (typeSpinner.selectedItemPosition) {
                0 -> "MCQ"
                1 -> "SHORT"
                2 -> "LONG"
                3 -> "FILL_BLANK"
                4 -> "MIXED"
                else -> "MCQ"
            }

            when {
                topic.length < 2 -> {
                    message.text = "Please enter a valid topic."
                    message.setTextColor(red)
                }

                topic.length > 100 -> {
                    message.text = "Topic must be under 100 characters."
                    message.setTextColor(red)
                }

                number == null || number !in 1..100 -> {
                    message.text = "Enter a number between 1 and 100."
                    message.setTextColor(red)
                }

                isGeneratingAI -> return@addButton

                else -> {
                    generateAIQuiz(
                        topic,
                        difficulty,
                        number,
                        questionType,
                        generateButton,
                        progress,
                        message
                    )
                }
            }
        }

        addSpace(12)

        addCard(
            "How it works",
            "Enter a topic, select difficulty, question type and question count. Gemini AI will generate your quiz."
        )

        addText("Internet connection is required.", 12f, secondaryColor)
    }

    private fun generateAIQuiz(
        topic: String,
        difficulty: String,
        number: Int,
        questionType: String,
        generateButton: Button,
        progress: ProgressBar,
        message: TextView
    ) {
        isGeneratingAI = true
        generateButton.isEnabled = false
        progress.visibility = View.VISIBLE

        message.text = "Gemini AI is generating your questions..."
        message.setTextColor(blue)

        Thread {
            var connection: HttpURLConnection? = null

            try {
                val url = URL("$BASE_URL/generate-quiz")
                connection = url.openConnection() as HttpURLConnection

                connection.requestMethod = "POST"
                connection.connectTimeout = 15000
                connection.readTimeout = 300000
                connection.doOutput = true

                connection.setRequestProperty(
                    "Content-Type",
                    "application/json; charset=UTF-8"
                )

                val request = JSONObject().apply {
                    put("topic", topic)
                    put("difficulty", difficulty)
                    put("num_questions", number)
                    put("question_type", questionType)
                }

                OutputStreamWriter(
                    connection.outputStream,
                    Charsets.UTF_8
                ).use {
                    it.write(request.toString())
                    it.flush()
                }

                val responseCode = connection.responseCode

                val responseStream = if (responseCode in 200..299) {
                    connection.inputStream
                } else {
                    connection.errorStream
                        ?: throw Exception("Server returned error $responseCode")
                }

                val responseText = BufferedReader(
                    InputStreamReader(responseStream)
                ).use {
                    it.readText()
                }

                if (responseCode !in 200..299) {
                    throw Exception("Server Error ($responseCode): $responseText")
                }

                val response = JSONObject(responseText)
                val array = response.getJSONArray("questions")

                val generatedQuestions = mutableListOf<Question>()

                for (i in 0 until array.length()) {
                    val item = array.getJSONObject(i)

                    val questionText = item.getString("question")
                    val type = item.getString("type")

                    val optionsArray = item.optJSONArray("options")
                        ?: org.json.JSONArray()

                    val options = mutableListOf<String>()

                    for (j in 0 until optionsArray.length()) {
                        options.add(optionsArray.getString(j))
                    }

                    val answerIndex = if (item.isNull("correct_answer_index")) {
                        -1
                    } else {
                        item.optInt("correct_answer_index", -1)
                    }

                    if (type == "MCQ") {
                        if (options.size != 4) {
                            throw Exception(
                                "MCQ must have four options in question ${i + 1}"
                            )
                        }

                        if (answerIndex !in 0..3) {
                            throw Exception(
                                "Invalid MCQ answer in question ${i + 1}"
                            )
                        }
                    }

                    val correctAnswer = item.optString(
                        "correct_answer",
                        ""
                    )

                    if (type != "MCQ" && correctAnswer.isBlank()) {
                        throw Exception(
                            "Missing correct answer in question ${i + 1}"
                        )
                    }

                    val acceptedArray = item.optJSONArray("accepted_answers")
                        ?: org.json.JSONArray()

                    val acceptedAnswers = mutableListOf<String>()

                    for (j in 0 until acceptedArray.length()) {
                        acceptedAnswers.add(
                            acceptedArray.getString(j)
                        )
                    }

                    generatedQuestions.add(
                        Question(
                            question = questionText,
                            options = options,
                            answer = answerIndex,
                            explanation = item.optString(
                                "explanation",
                                "No explanation available."
                            ),
                            difficulty = difficulty,
                            type = type,
                            correctAnswer = correctAnswer,
                            acceptedAnswers = acceptedAnswers,
                            marks = item.optInt("marks", 1)
                        )
                    )
                }

                if (generatedQuestions.size != number) {
                    throw Exception(
                        "Expected $number questions but received ${generatedQuestions.size}"
                    )
                }

                runOnUiThread {
                    isGeneratingAI = false
                    progress.visibility = View.GONE
                    generateButton.isEnabled = true

                    selectedCategory = "AI: $topic"
                    selectedDifficulty = difficulty

                    quizQuestions = generatedQuestions
                    specialQuizMode = true
                    isDailyChallenge = false

                    Toast.makeText(
                        this,
                        "AI Quiz generated successfully!",
                        Toast.LENGTH_LONG
                    ).show()

                    startNewQuiz()
                }

            } catch (e: Exception) {
                runOnUiThread {
                    isGeneratingAI = false
                    progress.visibility = View.GONE
                    generateButton.isEnabled = true

                    message.text = "Error: ${e.message}"
                    message.setTextColor(red)
                }
            } finally {
                connection?.disconnect()
            }
        }.start()
    }


    private fun submitWrittenAnswer(
        question: Question,
        answerField: EditText,
        submitButton: Button
    ) {
        val studentAnswer = answerField.text.toString().trim()

        if (studentAnswer.isEmpty()) {
            answerField.error = "Please enter your answer"
            return
        }

        questionAnswered = true
        submitButton.isEnabled = false

        Thread {
            try {
                val url = URL("$BASE_URL/evaluate-answer")
                val connection = url.openConnection() as HttpURLConnection

                connection.requestMethod = "POST"
                connection.connectTimeout = 15000
                connection.readTimeout = 120000
                connection.doOutput = true
                connection.setRequestProperty(
                    "Content-Type",
                    "application/json"
                )

                val requestBody = JSONObject().apply {
                    put("question", question.question)
                    put("question_type", question.type)
                    put("student_answer", studentAnswer)
                    put("correct_answer", question.correctAnswer)
                    put("accepted_answers", JSONArray(question.acceptedAnswers))
                    put("max_marks", question.marks)
                }

                connection.outputStream.use {
                    it.write(requestBody.toString().toByteArray(Charsets.UTF_8))
                }

                val responseCode = connection.responseCode

                if (responseCode !in 200..299) {
                    throw Exception("Server error: $responseCode")
                }

                val response = connection.inputStream.bufferedReader().use {
                    it.readText()
                }

                connection.disconnect()

                val result = JSONObject(response)

                val awardedMarks = result.optDouble("score", 0.0)
                    .coerceIn(0.0, question.marks.toDouble())
                    .let { it.roundToInt() }

                val maxMarks = question.marks
                val feedback = result.optString("feedback", "Answer evaluated.")
                val correctAnswer = result.optString(
                    "correct_answer"
                ).ifBlank {
                    question.correctAnswer
                }
                runOnUiThread {
                    score += awardedMarks

                    if (awardedMarks >= maxMarks) {
                        correctCount++
                    } else {
                        wrongCount++
                    }

                    sessionReview.put(JSONObject().apply {
                        put("question", question.question)
                        put("type", question.type)
                        put("options", JSONArray())
                        put("correct", -1)
                        put("selected", studentAnswer)
                        put("correct_answer_text", correctAnswer)
                        put("accepted_answers", JSONArray(question.acceptedAnswers))
                        put("score", awardedMarks)
                        put("max_marks", maxMarks)
                        put("feedback", feedback)
                    })

                    answerField.isEnabled = false
                    submitButton.isEnabled = false

                    feedbackLabel.text =
                        "Marks: $awardedMarks / $maxMarks\n\n" +
                                "$feedback\n\n" +
                                "Correct Answer: $correctAnswer"

                    feedbackLabel.setTextColor(
                        if (awardedMarks >= maxMarks) green else Color.rgb(220, 140, 40)
                    )

                    nextButton.visibility = View.VISIBLE
                }

            } catch (e: Exception) {
                runOnUiThread {
                    questionAnswered = false
                    submitButton.isEnabled = true

                    feedbackLabel.text =
                        "Answer checking failed: ${e.message}\nPlease try again."

                    feedbackLabel.setTextColor(red)
                }
            }
        }.start()
    }

    private fun achievements() {

        // Read saved local data first; it is reassigned after cloud refresh.
        var h = try {
            JSONArray(prefs.getString("history", "[]") ?: "[]")
        } catch (_: Exception) {
            JSONArray()
        }

        var totalPoints = 0
        var perfectCount = 0

        fun calculateStats() {
            totalPoints = 0
            perfectCount = 0

            for (i in 0 until h.length()) {
                val item = h.optJSONObject(i) ?: continue

                val score = item.optInt("score")
                val totalMarks = item.optInt(
                    "totalMarks",
                    item.optInt("total")
                )

                totalPoints += score

                if (totalMarks > 0 && score >= totalMarks) {
                    perfectCount++
                }
            }
        }

        fun renderAchievements() {
            calculateStats()

            val quizCount = h.length()
            val currentStreak = prefs.getInt("daily_streak", 0)
            val bestStreak = prefs.getInt("daily_best_streak", 0)

            val revisionItems = try {
                JSONArray(
                    prefs.getString("wrong_questions", "[]") ?: "[]"
                )
            } catch (_: Exception) {
                JSONArray()
            }

            body.removeAllViews()

            addText("🏆", 55f, orange, true)
            addText("Achievements", 25f, textColor, true)
            addText(
                "Your learning milestones and rewards.",
                14f,
                secondaryColor
            )
            addSpace(12)

            addCard(
                "📚 Quiz Explorer",
                "$quizCount quizzes completed"
            )

            addCard(
                "⭐ Point Collector",
                "$totalPoints total points earned"
            )

            addCard(
                "💯 Perfect Performer",
                "$perfectCount perfect quizzes"
            )

            addCard(
                "🔥 Daily Streak",
                "$currentStreak current days | Best: $bestStreak days"
            )

            addCard(
                "🧠 Smart Revision",
                "${revisionItems.length()} questions waiting for revision"
            )

            addSpace(12)

            addText(
                "Keep learning to unlock more milestones!",
                14f,
                mint,
                true
            )

            if (quizCount == 0) {
                addCard(
                    "Start Your Journey",
                    "Complete your first quiz to unlock your achievements.",
                    "🚀"
                )
            }
        }

        // Display local achievements immediately
        renderAchievements()

        // Refresh from Firebase if logged in and online
        val uid = auth.currentUser?.uid ?: return
        val userRef = db.collection("users").document(uid)

        userRef.collection("quizHistory")
            .get()
            .addOnSuccessListener { historySnapshot ->

                val updatedHistory = JSONArray()

                var updatedPoints = 0
                var updatedPerfectCount = 0

                for (document in historySnapshot.documents) {
                    val item = JSONObject()

                    val score =
                        (document.getLong("score") ?: 0L).toInt()

                    val totalMarks =
                        (document.getLong("totalMarks")
                            ?: document.getLong("total")
                            ?: 0L).toInt()

                    item.put(
                        "category",
                        document.getString("category") ?: "General"
                    )
                    item.put("score", score)
                    item.put(
                        "total",
                        (document.getLong("total") ?: 0L).toInt()
                    )
                    item.put(
                        "correct",
                        (document.getLong("correct") ?: 0L).toInt()
                    )
                    item.put("totalMarks", totalMarks)

                    updatedHistory.put(item)

                    updatedPoints += score

                    if (totalMarks > 0 && score >= totalMarks) {
                        updatedPerfectCount++
                    }
                }

                userRef.collection("dailyStats")
                    .document("streak")
                    .get()
                    .addOnSuccessListener { streakDocument ->

                        val updatedCurrentStreak =
                            (streakDocument.getLong("currentStreak")
                                ?: 0L).toInt()

                        val updatedBestStreak =
                            (streakDocument.getLong("bestStreak")
                                ?: 0L).toInt()

                        userRef.collection("revisionBank")
                            .document("data")
                            .get()
                            .addOnSuccessListener { revisionDocument ->

                                val updatedRevision = try {
                                    JSONArray(
                                        revisionDocument.getString("items") ?: "[]"
                                    )
                                } catch (_: Exception) {
                                    JSONArray()
                                }

                                // Save refreshed data locally
                                prefs.edit()
                                    .putString(
                                        "history",
                                        updatedHistory.toString()
                                    )
                                    .putString(
                                        "wrong_questions",
                                        updatedRevision.toString()
                                    )
                                    .putInt(
                                        "daily_streak",
                                        updatedCurrentStreak
                                    )
                                    .putInt(
                                        "daily_best_streak",
                                        updatedBestStreak
                                    )
                                    .apply()

                                // Save achievement statistics in Firebase
                                userRef.collection("achievementStats")
                                    .document("data")
                                    .set(
                                        mapOf(
                                            "quizCount" to updatedHistory.length(),
                                            "totalPoints" to updatedPoints,
                                            "perfectCount" to updatedPerfectCount,
                                            "revisionCount" to updatedRevision.length(),
                                            "currentStreak" to updatedCurrentStreak,
                                            "bestStreak" to updatedBestStreak,
                                            "updatedAt" to System.currentTimeMillis()
                                        )
                                    )

                                // Refresh only if still on Achievements screen
                                if (current == "Achievements") {
                                    // Replace the local history reference with refreshed data.
                                    // JSONArray does not provide clear() on this Android API.
                                    h = updatedHistory
                                    renderAchievements()
                                }
                            }
                    }
            }
    }

    private fun about() {
        body.gravity = Gravity.CENTER
        addBrainIllustration(132)
        addText("AI Quiz Zone", 29f, blue, true)
        addText("Version 2.1", 15f, secondaryColor, true)
        addSpace(12)
        addCard("About This App", "AI Quiz Zone is an educational quiz application designed to help students practice different subjects.")
        addCard("Features", "AI-generated quizzes, five question types, daily challenges and streaks, achievement badges, smart revision, bookmarks and performance analytics.")
        addCard("Question Bank", "180 predefined questions: 10 Easy, 10 Medium and 10 Hard questions in each category.")
        addCard("Storage", "Account information, preferences and quiz history are stored locally on your device.")
        addCard("Development", "Developed using Kotlin and Android native UI components.")
        addCard(
            "AI Information",
            "Gemini AI generates quizzes based on your selected topic, difficulty and question count."
        )
        addText("Thank you for using AI Quiz Zone!", 14f, mint, true)
    }

    override fun onDestroy() {
        timer?.cancel()
        super.onDestroy()
    }
}