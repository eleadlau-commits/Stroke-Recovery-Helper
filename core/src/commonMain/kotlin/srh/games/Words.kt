package srh.games

/**
 * Common short English words (3 to 8 letters), so a wrong letter in Missing letter never spells a real word (CUP with T: CUT).
 * Not a dictionary: everyday words an adult reader would recognise, which is what matters for a fair choice.
 */
object CommonWords {
    private const val LIST = """
ace act add ado age ago aid aim air all and ant any ape apt arc are ark arm art ash ask ate awe axe bad bag ban bar bat bay bed bee beg bet bib bid big bin bit
boa bob bog boo bow box boy bra bud bug bun bus but buy bye cab can cap car cat cob cod cog con cop cot cow coy cry cub cue cup cur cut dab dad dam day den dew
did die dig dim din dip doe dog don dot dry dub due dug dun duo dye ear eat ebb egg ego elf elk elm emu end era eve ewe eye fad fan far fat fax fed fee fen few
fig fin fir fit fix flu fly foe fog for fox fry fun fur gab gag gal gap gas gay gel gem get gig gin god got gum gun gut guy gym had ham has hat hay hem hen her
hew hey hid him hip his hit hob hog hop hot how hub hue hug hum hut ice icy ill imp ink inn ion ire irk its ivy jab jam jar jaw jay jet jig job jog jot joy jug
jut keg ken key kid kin kit lab lad lag lap law lay lea led leg let lid lie lip lit log lot low lug mad man map mar mat maw may men met mew mid mix mob mod mom
mop mow mud mug mum nab nag nap nay net new nib nil nip nit nod nor not now nun nut oak oar oat odd ode off oft oil old one opt orb ore our out owe owl own pad
pal pan par pat paw pay pea peg pen pep per pet pew pie pig pin pit ply pod pop pot pow pro pry pub pug pun pup pus put rag ram ran rap rat raw ray red ref rib
rid rig rim rip rob rod roe rot row rub rue rug rum run rut rye sad sag sap sat saw say sea see set sew sex she shy sin sip sir sis sit six ski sky sly sob sod
son sow soy spa spy sty sub sue sum sun sup tab tad tag tan tap tar tax tea tee ten the tic tie tin tip toe ton too top tot tow toy try tub tug two urn use van
vat vet vex via vie vow wad wag war was wax way web wed wee wet who why wig win wit woe wok won woo wow yak yam yap yaw yea yes yet yew you zap zip zoo
able ache acid acre aged aide ally also arch area army aunt away baby back bake bald ball band bank bare bark barn base bath bead beak beam bean bear beat beef
been beer bell belt bend bent best bike bill bind bird bite blow blue boat body boil bold bolt bomb bond bone book boot bore born boss both bowl bulb bull burn
bush busy cafe cage cake calf call calm came camp cane card care cart case cash cast cave cell chin chip city clap claw clay clip club coal coat code coin cold
comb come cook cool cope copy cord core corn cost crab crew crib crop crow cube curb cure curl cute dale dame damp dare dark dart dash date dawn days dead deaf
deal dear debt deck deed deep deer desk dial dice diet dime dine dirt dish dive dock does doll dome done door dose dove down drag draw drew drip drop drum duck
dull dumb dump dune dusk dust duty each earn ease east easy edge else even ever exam exit face fact fade fail fair fake fall fame farm fast fate fear feed feel
feet fell felt fern file fill film find fine fire firm fish fist five flag flat flaw fled flew flip flow foam foil fold folk food fool foot fork form fort four
free frog from fuel full fund fuse gain game gang gate gave gear gift girl give glad glow glue goal goat gold golf gone good gown grab gram gray grew grey grid
grin grip grow gulf hair half hall halt hand hang hard harm hate have hawk head heal heap hear heat heel held hell helm help herb herd here hero hide high hike
hill hint hire hold hole holy home hood hook hope horn hose host hour huge hung hunt hurt idea inch iron item jail jazz jeep joke jump jury just keen keep kept
kick kill kind king kiss kite knee knew knit knob knot know lace lack lady laid lake lamb lamp land lane last late lawn lazy lead leaf leak lean leap left lend
lens less lick life lift like lime line link lion list live load loaf loan lock loft long look loop lord lose loss lost loud love luck lump lung made mail main
make male mall many mark mask mass mast mate meal mean meat meet melt menu mere mess mice mild mile milk mill mind mine mint miss mist mole mood moon more moss
most moth move much mule must nail name navy near neat neck need nest news next nice nine none noon nose note noun oath obey once only open oven over pace pack
page paid pail pain pair pale palm pane park part pass past path peak pear peel pest pick pile pill pine pink pipe plan play plot plug plum poem poet pole poll
pond pony pool poor pork port pose post pour pray prey pull pump pure push race rack rage raid rail rain rake ramp rang rank rare rate read real rear rely rent
rest rice rich ride ring riot rise risk road roar robe rock rode role roll roof room root rope rose rude ruin rule rush rust safe sage said sail sake sale salt
same sand sang save seal seat seed seek seem seen self sell send sent shed ship shoe shop shot show shut sick side sigh sign silk sing sink site size skin skip
slam slap sled slid slim slip slot slow snap snow soap sock sofa soft soil sold sole some song soon sore sort soul soup sour spin spot star stay stem step stew
stir stop such suit sung sunk sure swan swim tail take tale talk tall tame tank tape task taxi team tear tell tend tent term test text than that them then they
thin this tide tidy tile till time tiny tire toad told toll tomb tone took tool tour town trap tray tree trim trip true tube tuck tune turn twin type ugly unit
upon used vase vast verb very vest view vine visit vote wade wage wait wake walk wall want ward warm warn wash wave weak wear weed week well went were west what
when whip wide wife wild will wind wine wing wipe wire wise wish with woke wolf wood wool word wore work worm worn wrap yard yarn year yell your zero zone
apple about above after again agree alarm alone along angry ankle apron baker beach bench berry black blade blame blank blast bleed blind block blood blown
board brain brake bread break brick bride brush build bunch cable camel candy cards chain chair chalk charm cheap check cheek chess chest chick child chips
clean clear clerk climb clock close cloth cloud coach coast couch cough count cover crane crash cream crisp cross crowd crown crumb crust curve daily dance
diary dirty ditch dough dozen drain dream dress drink drive eagle early earth eight empty enjoy enter equal error event every extra faint fairy faith false
fancy feast fence ferry field fifth fight final first flame flash flesh float flock flood floor flour fluid flute focus force forty found frame fresh fruit
funny ghost giant glass globe glove goose grain grand grape grass grave great green grill group guard guess guest guide happy heart heavy hedge horse hotel
house human humor ideal image juice knife label lemon level light limit linen liver local lodge lorry lucky lunch magic maple march match maybe mayor medal
melon metal meter money month motor mouse mouth movie music nerve never night noise north nurse ocean offer often olive onion orange order other otter owner
paint panel paper party pasta paste patch peace peach pearl pedal penny phone photo piano piece pilot pizza place plain plane plant plate point porch pound
power press price pride print prize proud purse queen quick quiet radio raise ranch razor reach ready relax river roast robin rough round royal ruler salad
sauce scale scarf scene scent score screw seven shade shake shape share shark sharp sheep sheet shelf shell shirt shock shoes short shout sight silly skirt
sleep slice slide smell smile smoke snack snail snake sneer solid sound south space spade spare speak spell spend spice spill spine spoon sport spray squad
stack staff stage stain stair stamp stand start state steak steam steel stick still stock stone stool storm story stove straw stray strip study sugar sunny
swamp sweet swing table taste teach teeth thank thick thief thing think three throw thumb tiger tired title toast today tooth topic torch total touch towel
tower toxic trace track trade trail train treat trend trial tribe trick truck trunk trust truth twice uncle under upset urban usual valve video visit voice
waist waste watch water wheat wheel where while white whole woman world worry worse write wrong yacht young youth zebra
"""
    val en: Set<String> by lazy { LIST.split(' ', '\n').filter { it.isNotBlank() }.map { it.uppercase() }.toSet() }
}
