import React, { useState } from 'react';
import { SectionTitle } from './Library';
import Logo from './Logo';
import { BotIcon, CheckIcon, ChevronDownIcon, HeadphonesIcon, InfoIcon, SmartphoneIcon, StarIcon, XIcon } from './Icons';

// ---------------------------------------------------------------------------
// How it works strip
// ---------------------------------------------------------------------------
export function HowItWorks() {
  const steps = [
    {
      Icon: SmartphoneIcon,
      title: 'اختار أغنية',
      text: 'من تليفونك أو كمبيوترك — MP3 أو WAV أو أي صيغة صوت شائعة.',
    },
    {
      Icon: BotIcon,
      title: 'بنفصل بالذكاء الاصطناعي',
      text: 'نموذج Demucs بيفرّق بين الصوت والموسيقى مسار مسار، مش خدعة إيكوالايزر.',
    },
    {
      Icon: HeadphonesIcon,
      title: 'اسمع وبدّل لحظياً',
      text: 'الأصلية / الصوت بس / الموسيقى بس — من نفس الثانية، وتحميل MP3 أو WAV.',
    },
  ];
  return (
    <section className="grid sm:grid-cols-3 gap-4">
      {steps.map((s, i) => (
        <div key={s.title} className="card rounded-3xl p-5 text-center">
          <div className="flex justify-center mb-3 text-gold-400"><s.Icon size={34} /></div>
          <p className="font-black text-lg">
            {i + 1}. {s.title}
          </p>
          <p className="text-white/60 font-semibold mt-1 leading-relaxed">{s.text}</p>
        </div>
      ))}
    </section>
  );
}

// ---------------------------------------------------------------------------
// Pricing
// ---------------------------------------------------------------------------
export function Pricing({ limits, isPro }) {
  const remaining = limits?.remaining;

  return (
    <section id="pricing" className="scroll-mt-24">
      <SectionTitle
        title="الأسعار"
        subtitle="ابدأ مجاناً — ولو عايز أكتر، برو عندك"
        icon={<StarIcon size={26} className="text-gold-400" />}
      />
      <div className="grid sm:grid-cols-2 gap-4 max-w-3xl mx-auto">
        {/* Free */}
        <div className="card rounded-3xl p-6 relative">
          <p className="font-black text-xl text-sea-300">الخطة المجانية</p>
          <p className="text-4xl font-black mt-2">
            0 <span className="text-base text-white/50 font-bold">جنيه — للأبد</span>
          </p>
          <ul className="mt-5 space-y-2.5 font-semibold text-white/80">
            <FeatureItem>٣ أغاني في اليوم</FeatureItem>
            <FeatureItem>لحد ٥ دقايق للأغنية</FeatureItem>
            <FeatureItem>الصوت بس + الموسيقى بس (MP3)</FeatureItem>
            <FeatureItem>من غير حساب ولا تسجيل</FeatureItem>
            <FeatureItem off>WAV والمسارات الأربعة</FeatureItem>
          </ul>
          {typeof remaining === 'number' && (
            <p className="mt-5 text-center rounded-xl bg-abyss-950/60 border border-white/10 px-3 py-2.5 font-bold text-sm">
              فاضلك النهاردة: <span className="text-gold-400">{remaining}</span> أغاني مجانية
            </p>
          )}
          <button
            type="button"
            onClick={() => document.getElementById('upload')?.scrollIntoView({ behavior: 'smooth' })}
            className="mt-4 w-full rounded-2xl py-3.5 font-black bg-white/8 border border-white/15 hover:bg-white/12 transition"
          >
            ابدأ مجاناً
          </button>
        </div>

        {/* Pro */}
        <div className="rounded-3xl p-6 relative border-2 border-gold-500/70 bg-gradient-to-b from-gold-500/15 to-abyss-850/90 shadow-gold">
          <span className="absolute -top-3.5 start-6 rounded-full btn-gold px-3 py-1 text-xs font-black">
            الأكثر اختياراً
          </span>
          <p className="font-black text-xl text-gold-400">برو</p>
          <p className="text-4xl font-black mt-2">
            اشتراك <span className="text-base text-white/50 font-bold">شهري</span>
          </p>
          <ul className="mt-5 space-y-2.5 font-semibold text-white/85">
            <FeatureItem>أغاني بلا حدود</FeatureItem>
            <FeatureItem>لحد ١٠ دقايق للأغنية</FeatureItem>
            <FeatureItem>تصدير WAV بجودة أصلية</FeatureItem>
            <FeatureItem>فصل ٤ مسارات (صوت/طبول/بيز/باقي)</FeatureItem>
            <FeatureItem>أولوية في صف الانتظار</FeatureItem>
          </ul>
          <button
            type="button"
            onClick={() => document.getElementById('upload')?.scrollIntoView({ behavior: 'smooth' })}
            className="btn-gold mt-5 w-full rounded-2xl py-3.5 font-black"
          >
            {isPro ? 'برو مفعّل عندك' : 'اشترك في برو'}
          </button>
          <p className="mt-3 text-center text-xs text-white/45 font-semibold">
            الدفع والتفعيل بيتم من النسخة الكاملة — راسلنا لو عندك اشتراك وعايز تربطه.
          </p>
        </div>
      </div>
    </section>
  );
}

// ---------------------------------------------------------------------------
// FAQ
// ---------------------------------------------------------------------------
const FAQS = [
  {
    q: 'بيشتغل على أي أغنية؟',
    a: 'على معظم الأغاني: MP3 وM4A وWAV وOGG وFLAC وOpus وAAC. لو الأغنية صوتها واضح وموسيقاها مفصولة كويس في الميكس الأصلي، النتيجة هتكون أحسن. الأغاني اللي الصوت مدفون فيها وسط الموسيقى ممكن تطلع أقل نقاءً — بس هتسمع الفرق على طول.',
  },
  {
    q: 'بياخد وقت قد ايه؟',
    a: 'الفصل الحقيقي بالذكاء الاصطناعي بياخد وقت: الرفع على حسب سرعة النت، والفصل نفسه من دقيقة لخمس دقايق تقريباً على حسب طول الأغنية وضغط السيرفر. بنوريك التقدم الحقيقي أول بأول — مش هنوعدك بنتيجة فورية كدابة.',
  },
  {
    q: 'هو فعلاً بيشيل الموسيقى ولا بيوطّي الصوت وخلاص؟',
    a: 'بيشيلها فعلاً. بنستخدم نموذج Demucs للفصل الذكي (المصدر المفتوح من Meta) اللي بيتعلم يفرّق بين الصوت البشري والآلات. مش إيكوالايزر ولا خدعة القناة اللي في النص — دي طرق قديمة ونتيجتها وحشة، وإحنا ما بنعملهاش.',
  },
  {
    q: 'خصوصيتي؟ الأغنية بتروّح فين؟',
    a: 'الأغنية بتترفع للسيرفر عشان تتفصل، وملفاتك بتتمسح تلقائياً من السيرفر بعد ساعة واحدة. مكتبتك محفوظة في متصفحك إنت بس. من غير حساب ولا تتبع.',
  },
  {
    q: 'هل ينفع أستخدم صَفا لأي أغنية؟',
    a: 'استخدم صَفا بس مع الأغاني اللي عندك حقوق استخدامها (أغانيك، أو أغاني عندك تصريح). إحنا ما بنشجعش أي استخدام ينتهك حقوق الناشرين أو الفنانين.',
  },
  {
    q: 'إيه الفرق بين الصوت بس والموسيقى بس؟',
    a: '«الصوت بس» (Acapella) هو صوت المغني من غير أي موسيقى — حلو للكاريوكي والريمكس والتعليق. «الموسيقى بس» (Instrumental) هي الموسيقى من غير غنا — حلوة للخلفية والمونتاج. تقدر تسمع الاتنين وتتبدل بينهم والأصلية من نفس الثانية عشان تقارن.',
  },
  {
    q: 'الخطة المجانية تكفي؟',
    a: 'المجانية: ٣ أغاني في اليوم، لحد ٥ دقايق، MP3. برو: بلا حدود، لحد ١٠ دقايق، تصدير WAV، وفصل ٤ مسارات منفصلة، وأولوية في الانتظار.',
  },
];

export function Faq() {
  const [open, setOpen] = useState(0);
  return (
    <section id="faq" className="scroll-mt-24">
      <SectionTitle title="أسئلة شائعة" subtitle="كل اللي محتاج تعرفه قبل ما تبدأ" icon={<InfoIcon size={26} className="text-gold-400" />} />
      <div className="max-w-3xl mx-auto space-y-3">
        {FAQS.map((f, i) => {
          const isOpen = open === i;
          return (
            <div key={f.q} className="card rounded-2xl overflow-hidden">
              <button
                type="button"
                onClick={() => setOpen(isOpen ? -1 : i)}
                className="w-full flex items-center justify-between gap-3 px-5 py-4 text-start font-black text-lg"
              >
                {f.q}
                <span className={`text-white/60 transition-transform ${isOpen ? 'rotate-180' : ''}`}><ChevronDownIcon size={20} /></span>
              </button>
              {isOpen && (
                <p className="px-5 pb-5 text-white/70 font-semibold leading-relaxed">{f.a}</p>
              )}
            </div>
          );
        })}
      </div>
    </section>
  );
}

// ---------------------------------------------------------------------------
// Footer
// ---------------------------------------------------------------------------
export function Footer() {
  return (
    <footer className="border-t border-white/10 mt-4">
      <div className="max-w-6xl mx-auto px-4 py-8 flex flex-col items-center gap-3 text-center">
        <Logo size={34} />
        <p className="font-bold text-white/70">
          Sound ASO — مشغّل موسيقى بخلفية من ذوقك، ومع صَفا إزالة موسيقى بضغطة واحدة
        </p>
        <p className="text-sm text-white/45 font-semibold max-w-xl leading-relaxed">
          استخدم صَفا بس مع الأغاني اللي تملك حقوقها أو عندك تصريح بيها. الملفات بتتمسح من
          السيرفر تلقائياً بعد ساعة. الفصل بالذكاء الاصطناعي — الجودة بتختلف من أغنية لأغنية.
        </p>
        <p className="text-xs text-white/35 font-semibold">
          Sound ASO © {new Date().getFullYear()} · صَفا لإزالة الموسيقى
        </p>
      </div>
    </footer>
  );
}

function FeatureItem({ children, off = false }) {
  return (
    <li className="flex items-center gap-2.5">
      {off ? (
        <XIcon size={17} className="shrink-0 text-white/40" />
      ) : (
        <CheckIcon size={17} className="shrink-0 text-gold-400" />
      )}
      <span className={off ? 'text-white/45' : undefined}>{children}</span>
    </li>
  );
}
