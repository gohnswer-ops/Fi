package com.nmr.instafinder.logic

import com.nmr.instafinder.data.Gender
import com.nmr.instafinder.data.Profile

/**
 * Free, offline gender ESTIMATE from bio pronouns/words and the first name.
 * Instagram doesn't publish gender, so this is a best guess; unclear accounts stay UNKNOWN
 * (the AI judge, when enabled, fills in more of those).
 */
object GenderGuess {
    private val FEMALE_WORDS = Regex(
        "\\b(she/her|she/they|she|her|mom|mum|mama|mommy|mother|wife|girl|girlie|woman|women|lady|queen|" +
            "sister|daughter|bride|girlboss|mompreneur|businesswoman|actress|waitress|hostess|ballerina)\\b|👩|👸|🙋‍♀️|💁‍♀️|🤰",
        RegexOption.IGNORE_CASE
    )
    private val MALE_WORDS = Regex(
        "\\b(he/him|he/they|dad|daddy|papa|father|husband|guy|man|gentleman|king|brother|son|groom|" +
            "businessman|sportsman)\\b|👨|🤴|🙋‍♂️|💁‍♂️|🧔",
        RegexOption.IGNORE_CASE
    )

    private val FEMALE = (
        "aaliyah abigail ada adriana agnes aisha aishwarya alexa alexandra alice alicia alina alisha alison alyssa amaka amal " +
            "amanda amara amber amelia amira amna amy ana anastasia andrea angela angelina anita anjali ann anna annie anu anushka " +
            "april aria ariana arya asha ashley asma audrey aurora ava ayesha bella bianca bridget brittany brooke camila " +
            "carla carmen caroline carolina cassandra catherine chandni charlotte chelsea chiara chloe christina claire clara " +
            "claudia daisy dalia dana daniela deepa deepika diana divya dua eleanor elena eliza elizabeth ella ellie elif elsa " +
            "emily emma erica esther eva evelyn farah fatima fatma fiona florence freya gabriela gemma georgia grace hafsa hana " +
            "hannah harper hayley heba hiba hina hira holly ines isabel isabella isha ivy jade jana jane janet jasmine jennifer " +
            "jessica jill joanna jody julia juliana julie kajal kanika kate katie kavya kayla kelly khadija kim kiran kriti " +
            "kylie laila lara laura lauren layla leah lena lily lina lisa lucy luna lydia madison maha maria mariam marina " +
            "marta mary maya megan meera mehak mia michelle mila mira mona monica nadia naina nancy natalia natasha neha nicole " +
            "nina noor nora nour olivia paige pallavi pooja priya priyanka rachel radhika rana rania rashmi rebecca riya rosa " +
            "rose ruby ruth sabrina sadia safa salma samantha sana sandra sara sarah sasha scarlett shreya shruti simran sneha " +
            "sofia sophia sophie stella sunita swati tanya tara tina valentina vanessa victoria vidya yasmin yasmine zara zainab zoe zoya"
        ).split(" ").toHashSet()

    private val MALE = (
        "aaron abdul abdullah adam aditya ahmad ahmed ajay akash akhil alex alexander ali amir amit anand andre andrew " +
            "anil ankit anthony arjun arnav aryan ashish ayaan ben benjamin bilal bob brandon brian carlos charles chris " +
            "christian christopher daniel danish david deepak dev diego dylan eddie edward elijah eric ethan faisal farhan " +
            "felix frank gabriel gaurav george hamza harry harsh hassan henry hussain ibrahim imran isaac ishaan ivan jack " +
            "jacob jake james jason javier jay john jonathan jose joseph josh joshua juan karan karim kevin khalid kunal kyle " +
            "leo liam lucas luis luke manish marco mark martin mason matt matthew max michael mihir mike mohamed mohammad " +
            "mohammed mohit muhammad mustafa nathan nick nikhil noah omar oscar owen pablo patrick paul peter rahul raj rajesh " +
            "rakesh ravi ricardo richard rishi robert rohan rohit ryan saad sachin sahil salman sam samuel sanjay saurabh " +
            "sebastian shahid shubham siddharth simon sohail steve steven sumit suresh tariq thomas tim tom tyler umar usman " +
            "varun vikas vikram vinay vishal waleed william yash yousef youssef yusuf zaid zain zayn"
        ).split(" ").toHashSet()

    fun guess(p: Profile): Gender {
        val text = p.bio + " " + p.fullName
        val f = FEMALE_WORDS.containsMatchIn(text)
        val m = MALE_WORDS.containsMatchIn(text)
        if (f && !m) return Gender.FEMALE
        if (m && !f) return Gender.MALE
        if (p.isBusiness && p.fullName.isBlank()) return Gender.UNKNOWN
        // First word of the display name, letters only, e.g. "Sara | Online Coach" -> "sara".
        val first = p.fullName.trim().split(Regex("[\\s|•·,._\\-]+")).firstOrNull()
            ?.filter { it.isLetter() }?.lowercase().orEmpty()
        return when {
            first.isBlank() -> Gender.UNKNOWN
            first in FEMALE -> Gender.FEMALE
            first in MALE -> Gender.MALE
            else -> Gender.UNKNOWN
        }
    }
}
